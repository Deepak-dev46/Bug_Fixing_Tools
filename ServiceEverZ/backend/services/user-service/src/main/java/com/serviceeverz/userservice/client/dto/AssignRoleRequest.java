package com.serviceeverz.userservice.client.dto;

// ── NEW (jBPM onboarding workflow): payload for role-service's
//    "assign role to user" internal endpoint, invoked from the
//    User Onboarding process's "Role Assignment" task. ──────────────────────
public class AssignRoleRequest {

    private String userId;
    private Long roleId;

    public AssignRoleRequest() {
    }

    public AssignRoleRequest(String userId, Long roleId) {
        this.userId = userId;
        this.roleId = roleId;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public Long getRoleId() {
        return roleId;
    }

    public void setRoleId(Long roleId) {
        this.roleId = roleId;
    }
}
