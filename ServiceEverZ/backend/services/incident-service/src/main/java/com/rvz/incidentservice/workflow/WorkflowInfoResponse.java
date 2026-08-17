package com.rvz.incidentservice.workflow;

public class WorkflowInfoResponse {
    private Long incidentId;
    private String workflowStage;
    private boolean escalatedToProblem;
    private Long linkedProblemId;

    public WorkflowInfoResponse() {}

    public WorkflowInfoResponse(Long incidentId, String workflowStage,
                                 boolean escalatedToProblem, Long linkedProblemId) {
        this.incidentId = incidentId;
        this.workflowStage = workflowStage;
        this.escalatedToProblem = escalatedToProblem;
        this.linkedProblemId = linkedProblemId;
    }

    public Long getIncidentId() { return incidentId; }
    public void setIncidentId(Long incidentId) { this.incidentId = incidentId; }

    public String getWorkflowStage() { return workflowStage; }
    public void setWorkflowStage(String workflowStage) { this.workflowStage = workflowStage; }

    public boolean isEscalatedToProblem() { return escalatedToProblem; }
    public void setEscalatedToProblem(boolean escalatedToProblem) { this.escalatedToProblem = escalatedToProblem; }

    public Long getLinkedProblemId() { return linkedProblemId; }
    public void setLinkedProblemId(Long linkedProblemId) { this.linkedProblemId = linkedProblemId; }
}
