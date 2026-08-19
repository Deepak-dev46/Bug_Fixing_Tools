package com.serviceeverz.rmoservice.assignment.dto;
 
import jakarta.validation.constraints.NotNull;
 
public class UpdateManagersRequest {
 
    @NotNull(message = "Resource Owner ID is required")
    private String resourceOwnerId;
 
    @NotNull(message = "L1 Manager ID is required")
    private String l1ManagerId;
 
    @NotNull(message = "L2 Manager ID is required")
    private String l2ManagerId;
 
    public String getResourceOwnerId() {
        return resourceOwnerId;
    }
 
    public void setResourceOwnerId(String resourceOwnerId) {
        this.resourceOwnerId = resourceOwnerId;
    }
 
    public String getL1ManagerId() {
        return l1ManagerId;
    }
 
    public void setL1ManagerId(String l1ManagerId) {
        this.l1ManagerId = l1ManagerId;
    }
 
    public String getL2ManagerId() {
        return l2ManagerId;
    }
 
    public void setL2ManagerId(String l2ManagerId) {
        this.l2ManagerId = l2ManagerId;
    }
}
 