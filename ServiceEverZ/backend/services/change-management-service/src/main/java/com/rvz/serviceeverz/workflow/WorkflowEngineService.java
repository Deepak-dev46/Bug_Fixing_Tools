package com.rvz.serviceeverz.workflow;

import org.kie.api.KieBase;
import org.kie.api.io.ResourceType;
import org.kie.api.runtime.KieSession;
import org.kie.api.runtime.process.ProcessInstance;
import org.kie.api.runtime.process.WorkflowProcessInstance;
import org.kie.internal.io.ResourceFactory;
import org.kie.internal.utils.KieHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;

import com.rvz.serviceeverz.workflow.handlers.FreezeConflictCheckHandler;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Embeds jBPM as a lightweight, in-process workflow engine (no jbpm-persistence-jpa / no
 * jbpm-human-task-service — see the pom.xml comment for why). Two BPMN2 processes are
 * loaded at startup from the classpath:
 *
 *   - "cabProcess"                  → resources/processes/cab-process.bpmn2                 (use case #31)
 *   - "freezeWindowApprovalProcess" → resources/processes/freeze-window-approval-process.bpmn2 (use case #38)
 *
 * Each call to {@link #startProcess} spins up a brand-new, dedicated {@link KieSession} for
 * that single process instance (this is the standard "self-managed process" embedding
 * pattern for jBPM without a RuntimeManager/persistence unit). Custom "pausing" tasks park
 * the process there until a REST call arrives and calls {@link #signal}, which resumes
 * execution synchronously in the same thread/request.
 *
 * IMPORTANT — durability trade-off: because there is no jBPM persistence unit, the BPMN
 * *token position* of an in-flight process only lives in this JVM's memory and is lost on
 * an application restart. The actual business data (ChangePlan / FreezeWindowApprovalRequest
 * rows, their `status` column, audit logs) is still fully persisted to MySQL by the calling
 * services on every transition, so nothing is silently lost — but a restart mid-approval
 * would require the SP/manager to re-submit that one in-flight item. For a CAB/freeze
 * approval flow (normally resolved within the same deployment's uptime) this is an
 * acceptable, well-documented trade-off; production hardening would swap this for
 * jbpm-persistence-jpa or a Kogito-based engine with an aligned Jakarta/Hibernate 6 stack.
 */
@Service
public class WorkflowEngineService {

    private static final Logger log = LoggerFactory.getLogger(WorkflowEngineService.class);

    public static final String CAB_PROCESS_ID = "cabProcess";
    public static final String FREEZE_APPROVAL_PROCESS_ID = "freezeWindowApprovalProcess";

    private static final String CAB_PROCESS_RESOURCE = "processes/cab-process.bpmn2";
    private static final String FREEZE_APPROVAL_PROCESS_RESOURCE = "processes/freeze-window-approval-process.bpmn2";

    private final FreezeConflictCheckHandler freezeConflictCheckHandler;

    private final PausingWorkItemHandler pausingHandler = new PausingWorkItemHandler();
    private final Map<String, Long> processInstanceByCorrelationKey = new ConcurrentHashMap<>();
    private final Map<Long, KieSession> sessionByProcessInstanceId = new ConcurrentHashMap<>();

    private KieBase kieBase;

    public WorkflowEngineService(FreezeConflictCheckHandler freezeConflictCheckHandler) {
        this.freezeConflictCheckHandler = freezeConflictCheckHandler;
    }

    @PostConstruct
    void init() {
        KieHelper kieHelper = new KieHelper();
        kieHelper.addResource(ResourceFactory.newClassPathResource(CAB_PROCESS_RESOURCE), ResourceType.BPMN2);
        kieHelper.addResource(ResourceFactory.newClassPathResource(FREEZE_APPROVAL_PROCESS_RESOURCE), ResourceType.BPMN2);
        try {
            // KieHelper#build() compiles every added BPMN2 resource and throws a
            // RuntimeException (with the parser/compiler messages) if any of them is invalid —
            // fail fast at application startup rather than on the first process start.
            this.kieBase = kieHelper.build();
        } catch (RuntimeException ex) {
            throw new IllegalStateException("Failed to build jBPM KieBase from BPMN2 process definitions.", ex);
        }
        log.info("jBPM KieBase initialised with processes: {}, {}", CAB_PROCESS_ID, FREEZE_APPROVAL_PROCESS_ID);
    }

    /**
     * Starts a brand-new process instance and registers all the custom WorkItemHandlers it
     * may reach. Returns the new process instance id (persisted by the caller for
     * debugging/observability — see ChangePlan#processInstanceId).
     */
    public long startProcess(String processId, String correlationKey, Map<String, Object> params) {
        KieSession ksession = kieBase.newKieSession();
        registerHandlers(ksession);

        ProcessInstance instance = ksession.startProcess(processId, params);
        long processInstanceId = instance.getId();

        sessionByProcessInstanceId.put(processInstanceId, ksession);
        processInstanceByCorrelationKey.put(correlationKey, processInstanceId);

        cleanupIfFinished(correlationKey, processInstanceId, ksession);
        log.info("Started jBPM process '{}' (instanceId={}) for correlationKey={}", processId, processInstanceId, correlationKey);
        return processInstanceId;
    }

    /**
     * Resumes a process that is currently parked at the custom task {@code taskName},
     * optionally setting process variables first (e.g. the manager's decision), then
     * completes the paused work item so the process advances synchronously.
     */
    public void signal(String correlationKey, String taskName, Map<String, Object> variablesToSet) {
        Long processInstanceId = processInstanceByCorrelationKey.get(correlationKey);
        if (processInstanceId == null) {
            throw new IllegalStateException("No active workflow found for '" + correlationKey + "'.");
        }
        KieSession ksession = sessionByProcessInstanceId.get(processInstanceId);
        if (ksession == null) {
            throw new IllegalStateException("Workflow session not found for '" + correlationKey + "'.");
        }
        PendingSignal pendingSignal = pausingHandler.takePending(processInstanceId, taskName);
        if (pendingSignal == null) {
            throw new IllegalStateException(
                "Process for '" + correlationKey + "' is not currently waiting at task '" + taskName + "'.");
        }

        WorkflowProcessInstance processInstance = (WorkflowProcessInstance) ksession.getProcessInstance(processInstanceId);
        if (processInstance == null) {
            throw new IllegalStateException("Process instance is no longer active for '" + correlationKey + "'.");
        }
        if (variablesToSet != null) {
            variablesToSet.forEach(processInstance::setVariable);
        }

        pendingSignal.getManager().completeWorkItem(pendingSignal.getWorkItem().getId(), Collections.emptyMap());

        cleanupIfFinished(correlationKey, processInstanceId, ksession);
    }

    /** True if the process for {@code correlationKey} is currently parked at {@code taskName}. */
    public boolean isWaitingAt(String correlationKey, String taskName) {
        Long processInstanceId = processInstanceByCorrelationKey.get(correlationKey);
        return processInstanceId != null && pausingHandler.isPending(processInstanceId, taskName);
    }

    /** True if there is still a live (non-completed) process instance for this correlation key. */
    public boolean isActive(String correlationKey) {
        return processInstanceByCorrelationKey.containsKey(correlationKey);
    }

    /**
     * Looks up the live process instance for an in-flight jBPM process by its id, so an
     * automatic (non-pausing) WorkItemHandler such as {@link FreezeConflictCheckHandler} can
     * read/write process variables while it executes. Returns null if the process instance
     * is unknown or has already finished.
     */
    public WorkflowProcessInstance getProcessInstance(long processInstanceId) {
        KieSession ksession = sessionByProcessInstanceId.get(processInstanceId);
        if (ksession == null) {
            return null;
        }
        return (WorkflowProcessInstance) ksession.getProcessInstance(processInstanceId);
    }

    private void registerHandlers(KieSession ksession) {
        ksession.getWorkItemManager().registerWorkItemHandler("ManagerReview", pausingHandler);
        ksession.getWorkItemManager().registerWorkItemHandler("ManualOverride", pausingHandler);
        ksession.getWorkItemManager().registerWorkItemHandler("Implement", pausingHandler);
        ksession.getWorkItemManager().registerWorkItemHandler("Close", pausingHandler);
        ksession.getWorkItemManager().registerWorkItemHandler("FreezeManagerReview", pausingHandler);
        ksession.getWorkItemManager().registerWorkItemHandler("FreezeConflictCheck", freezeConflictCheckHandler);
    }

    /** If the process instance has run to an end event, tear down its session/bookkeeping. */
    private void cleanupIfFinished(String correlationKey, long processInstanceId, KieSession ksession) {
        if (ksession.getProcessInstance(processInstanceId) == null) {
            sessionByProcessInstanceId.remove(processInstanceId);
            processInstanceByCorrelationKey.remove(correlationKey);
            pausingHandler.forget(processInstanceId);
            ksession.dispose();
            log.info("jBPM process instance {} (correlationKey={}) completed and was disposed", processInstanceId, correlationKey);
        }
    }
}
