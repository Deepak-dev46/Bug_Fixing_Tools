package com.serviceeverz.roleservice.dto;

import jakarta.validation.constraints.NotNull;

public class MapRoleRequest {
    @NotNull(message = "User ID is required")
    private String userId;
    @NotNull(message = "Role ID is required")
    private Long roleId;
    public String getUserId() { return userId; }
    public void setUserId(String v) { this.userId = v; }
    public Long getRoleId() { return roleId; }
    public void setRoleId(Long v) { this.roleId = v; }
}
