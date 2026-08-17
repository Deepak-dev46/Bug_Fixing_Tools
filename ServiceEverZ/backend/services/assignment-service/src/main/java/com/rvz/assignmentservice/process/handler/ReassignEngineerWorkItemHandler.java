package com.rvz.assignmentservice.process.handler;

import java.util.Collections;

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
 * Backs the "Reassign via Drools" task node, reached only when the boundary
 * timer on the acknowledgement task fires. Registered under
 * {@link ProcessConstants#REASSIGN_TASK}.
 *
 * This performs NO assignment decision-making of its own - it delegates
 * straight to {@code AssignmentServiceImpl#reassignFromWorkflowTimeout(...)},
 * which reuses the exact same Drools-backed selection logic
 * (AssignmentDecisionService + the existing round-robin selection) that the
 * old {@code AcknowledgementTimeoutScheduler} used. jBPM's only job here is
 * knowing *when* to call it and looping back to the acknowledgement task
 * afterwards.
 *
 * {@code AssignmentService} is {@code @Lazy} for the same reason as in
 * {@link EngineerAcknowledgementTaskHandler}: this handler is itself a
 * constructor dependency of {@code JbpmConfig#processKieSession}, which
 * {@code AssignmentServiceImpl} depends on to start processes. Eager
 * injection here would form the same kind of circular dependency; the
 * handler only needs {@code AssignmentService} once a work item actually
 * executes, long after context startup.
 */
@Component
public class ReassignEngineerWorkItemHandler implements WorkItemHandler {

    private static final Logger log = LoggerFactory.getLogger(ReassignEngineerWorkItemHandler.class);

    private final AssignmentService assignmentService;

    public ReassignEngineerWorkItemHandler(@Lazy AssignmentService assignmentService) {
        this.assignmentService = assignmentService;
    }

    @Override
    public void executeWorkItem(WorkItem workItem, WorkItemManager manager) {
        Long ticketId = toLong(workItem.getParameter(ProcessConstants.VAR_TICKET_ID));
        log.info("Acknowledgement timed out for ticketId={} - invoking Drools-backed reassignment", ticketId);

        try {
            assignmentService.reassignFromWorkflowTimeout(ticketId);
        } catch (Exception e) {
            log.error("Reassignment failed for ticketId={}: {}", ticketId, e.getMessage(), e);
        } finally {
            // Synchronous, one-shot task: complete immediately so the process
            // loops back to the acknowledgement task for the newly-assigned engineer.
            manager.completeWorkItem(workItem.getId(), Collections.emptyMap());
        }
    }

    @Override
    public void abortWorkItem(WorkItem workItem, WorkItemManager manager) {
        // No boundary event is attached to this node, so this is not expected
        // to be called in normal operation.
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
