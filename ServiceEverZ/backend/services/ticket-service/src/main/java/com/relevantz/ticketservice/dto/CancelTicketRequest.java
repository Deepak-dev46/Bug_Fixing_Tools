package com.relevantz.ticketservice.dto;

import jakarta.validation.constraints.NotBlank;

public class CancelTicketRequest {

    @NotBlank(message = "Cancellation reason is required")
    private String reason;

    private String cancelledBy;
    private String cancelledById;

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public String getCancelledBy() { return cancelledBy; }
    public void setCancelledBy(String cancelledBy) { this.cancelledBy = cancelledBy; }

    public String getCancelledById() { return cancelledById; }
    public void setCancelledById(String cancelledById) { this.cancelledById = cancelledById; }
}
