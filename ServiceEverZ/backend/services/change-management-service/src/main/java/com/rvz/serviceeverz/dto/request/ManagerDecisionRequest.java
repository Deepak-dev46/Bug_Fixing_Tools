package com.rvz.serviceeverz.dto.request;
import com.rvz.serviceeverz.enums.ChangeStatus;

import jakarta.validation.constraints.NotNull;

public class ManagerDecisionRequest {
    @NotNull(message = "Manager ID is required") private String managerId;
    @NotNull(message = "Decision is required") private ChangeStatus decision;
    private String comment;

    public ManagerDecisionRequest() {}
    public String getManagerId() { return managerId; } public void setManagerId(String v) { managerId = v; }
    public ChangeStatus getDecision() { return decision; } public void setDecision(ChangeStatus v) { decision = v; }
    public String getComment() { return comment; } public void setComment(String v) { comment = v; }
}
