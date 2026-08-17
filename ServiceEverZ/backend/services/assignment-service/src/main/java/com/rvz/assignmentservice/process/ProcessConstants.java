package com.rvz.assignmentservice.process;

public final class ProcessConstants {
    private ProcessConstants() {}

    public static final String PROCESS_ID = "engineerAcknowledgementProcess";

    // Must match the drools:taskName attributes in engineer-acknowledgement.bpmn2
    public static final String ACKNOWLEDGEMENT_TASK = "EngineerAcknowledgementTask";
    public static final String REASSIGN_TASK = "ReassignEngineerTask";

    // Must match the <bpmn2:property> names in engineer-acknowledgement.bpmn2
    public static final String VAR_TICKET_ID = "ticketId";
    public static final String VAR_TIMEOUT_DURATION = "timeoutDuration";
}
