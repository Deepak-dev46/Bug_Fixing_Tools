package com.rvz.assignmentservice.process.handler;

import org.kie.api.runtime.process.WorkItem;
import org.kie.api.runtime.process.WorkItemHandler;
import org.kie.api.runtime.process.WorkItemManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import com.rvz.assignmentservice.process.ProcessConstants;
import com.rvz.assignmentservice.service.AssignmentService;

/**
 * Backs the "Wait for Engineer Acknowledgement" task node. Registered under
 * {@link ProcessConstants#ACKNOWLEDGEMENT_TASK}.
 *
 * This deliberately does NOT complete the work item - it leaves it open so
 * the process instance parks here. It only records the
 * (processInstanceId, workItemId) against the ticket so that
 * {@code AssignmentProcessService#completeAcknowledgement(...)} can find
 * and complete it later, when the engineer acknowledges via the existing
 * {@code POST /api/assignments/acknowledge} endpoint. The boundary timer
 * attached to this node in the BPMN2 is what moves things along
 * automatically if no acknowledgement arrives in time.
 *
 * {@code AssignmentService} is injected {@code @Lazy}: this handler is
 * itself a constructor dependency of {@code JbpmConfig#processKieSession},
 * which {@code AssignmentServiceImpl} depends on (via
 * {@code AssignmentProcessService}) to start processes. Without
 * {@code @Lazy} that's a hard circular dependency
 * (assignmentServiceImpl -> assignmentProcessService -> processKieSession
 * -> engineerAcknowledgementTaskHandler -> assignmentServiceImpl). The
 * handler never actually needs {@code AssignmentService} until a work item
 * executes at runtime, well after context startup, so a lazy proxy here is
 * safe and avoids restructuring the bean graph.
 */
@Component
public class EngineerAcknowledgementTaskHandler implements WorkItemHandler {

    private static final Logger log = LoggerFactory.getLogger(EngineerAcknowledgementTaskHandler.class);

    private final AssignmentService assignmentService;

    public EngineerAcknowledgementTaskHandler(@Lazy AssignmentService assignmentService) {
        this.assignmentService = assignmentService;
    }

    @Override
    public void executeWorkItem(WorkItem workItem, WorkItemManager manager) {
        Long ticketId = toLong(workItem.getParameter(ProcessConstants.VAR_TICKET_ID));
        long processInstanceId = workItem.getProcessInstanceId();
        long workItemId = workItem.getId();

        log.info("Parking process instanceId={} at acknowledgement task (workItemId={}) for ticketId={}",
                processInstanceId, workItemId, ticketId);

        assignmentService.linkAcknowledgementWorkItem(ticketId, processInstanceId, workItemId);
        // Intentionally no manager.completeWorkItem(...) call here - the task
        // stays open until acknowledgeTicket() completes it, or the boundary
        // timer fires and cancels it (see abortWorkItem below).
    }

    @Override
    public void abortWorkItem(WorkItem workItem, WorkItemManager manager) {
        // Called by the engine when the boundary timer cancels this task.
        // No cleanup needed here - the reassignment task (which runs next)
        // updates the assignment and re-enters this node for the new engineer.
        log.info("Acknowledgement task timed out and was cancelled, workItemId={} ticketId={}",
                workItem.getId(), workItem.getParameter(ProcessConstants.VAR_TICKET_ID));
    }

    private Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Long l) {
            return l;
        }
        if (value instanceof Number n) {
            return n.longValue();
        }
        return Long.valueOf(value.toString());
    }
}
