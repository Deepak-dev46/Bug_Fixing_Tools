package com.serviceeverz.rmoservice.client.dto;

public class MapRoleRequest {

    private String userId;
    private Long roleId;

    public MapRoleRequest() {}

    public MapRoleRequest(String userId, Long roleId) {
        this.userId = userId;
        this.roleId = roleId;
    }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public Long getRoleId() { return roleId; }
    public void setRoleId(Long roleId) { this.roleId = roleId; }
}