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

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Use case #31 (Problem Service) — Problem-to-Known-Error Resolution.
 *
 * Embeds jBPM as a lightweight, in-process workflow engine (no jbpm-persistence-jpa / no
 * jbpm-human-task-service — see the pom.xml comment for why: those pull in a
 * javax.persistence + Hibernate 5 stack that clashes with this service's own Jakarta EE /
 * Hibernate 6 JPA entities). Two BPMN2 processes are loaded at startup from the classpath:
 *
 *   - "problemResolutionProcess"  → resources/processes/problem-resolution-process.bpmn2
 *        Problem Logged → RCA → Workaround Published → Known Error Recorded (Permanent Fix)
 *        → Closure, modelled as a long-running process with a human-task wait state at each
 *        ITIL stage (SubmitRca / ProvideWorkaround / ApplyPermanentFix / CloseProblem).
 *
 *   - "problemIncidentLinkProcess" → resources/processes/problem-incident-link-process.bpmn2
 *        A short-lived sub-process spawned once per ProblemIncidentLink, independent of the
 *        main resolution process's token position — it records the link event and completes
 *        immediately (no wait states), demonstrating the "sub-process links to related
 *        Incidents" part of the use case without blocking the main flow.
 *
 * Same durability trade-off as documented in the change-management-service's
 * WorkflowEngineService: an in-flight process's *token position* is in-memory only and does
 * not survive an app restart, but the actual Problem/KnownErrorRecord/ProblemIncidentLink
 * rows are always fully persisted to MySQL by the calling service on every transition.
 */
@Service
public class WorkflowEngineService {

    private static final Logger log = LoggerFactory.getLogger(WorkflowEngineService.class);

    public static final String PROBLEM_RESOLUTION_PROCESS_ID = "problemResolutionProcess";
    public static final String PROBLEM_INCIDENT_LINK_PROCESS_ID = "problemIncidentLinkProcess";

    private static final String PROBLEM_RESOLUTION_PROCESS_RESOURCE = "processes/problem-resolution-process.bpmn2";
    private static final String PROBLEM_INCIDENT_LINK_PROCESS_RESOURCE = "processes/problem-incident-link-process.bpmn2";

    private final PausingWorkItemHandler pausingHandler = new PausingWorkItemHandler();
    private final Map<String, Long> processInstanceByCorrelationKey = new ConcurrentHashMap<>();
    private final Map<Long, KieSession> sessionByProcessInstanceId = new ConcurrentHashMap<>();

    private KieBase kieBase;

    @PostConstruct
    void init() {
        KieHelper kieHelper = new KieHelper();
        kieHelper.addResource(ResourceFactory.newClassPathResource(PROBLEM_RESOLUTION_PROCESS_RESOURCE), ResourceType.BPMN2);
        kieHelper.addResource(ResourceFactory.newClassPathResource(PROBLEM_INCIDENT_LINK_PROCESS_RESOURCE), ResourceType.BPMN2);
        try {
            // KieHelper#build() compiles every added BPMN2 resource and throws a
            // RuntimeException (with the parser/compiler messages) if any of them is
            // invalid — fail fast at application startup rather than on the first process start.
            this.kieBase = kieHelper.build();
        } catch (RuntimeException ex) {
            throw new IllegalStateException("Failed to build jBPM KieBase from BPMN2 process definitions.", ex);
        }
        log.info("jBPM KieBase initialised with processes: {}, {}",
            PROBLEM_RESOLUTION_PROCESS_ID, PROBLEM_INCIDENT_LINK_PROCESS_ID);
    }

    /**
     * Starts a brand-new process instance and registers all the custom WorkItemHandlers it
     * may reach. Returns the new process instance id (persisted by the caller for
     * debugging/observability — see Problem#processInstanceId). If the process runs straight
     * through to an end event with no wait states (e.g. "problemIncidentLinkProcess"), the
     * session is disposed before this method even returns.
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
     * optionally setting process variables first, then completes the paused work item so the
     * process advances synchronously.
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

    private void registerHandlers(KieSession ksession) {
        ksession.getWorkItemManager().registerWorkItemHandler("SubmitRca", pausingHandler);
        ksession.getWorkItemManager().registerWorkItemHandler("ProvideWorkaround", pausingHandler);
        ksession.getWorkItemManager().registerWorkItemHandler("ApplyPermanentFix", pausingHandler);
        ksession.getWorkItemManager().registerWorkItemHandler("CloseProblem", pausingHandler);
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
