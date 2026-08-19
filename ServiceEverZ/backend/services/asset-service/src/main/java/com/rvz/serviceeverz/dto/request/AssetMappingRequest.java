package com.rvz.serviceeverz.dto.request;

import jakarta.validation.constraints.NotNull;

public class AssetMappingRequest {
	@NotNull(message = "Asset ID is required")
	private Long assetId;
	private Long ticketId;
	private String requestedByUserId;
	@NotNull(message = "Assigned SP ID is required")
	private String assignedBySpId;
	private String spRemarks;

	public Long getAssetId() {
		return assetId;
	}

	public void setAssetId(Long v) {
		assetId = v;
	}

	public Long getTicketId() {
		return ticketId;
	}

	public void setTicketId(Long v) {
		ticketId = v;
	}

	public String getRequestedByUserId() {
		return requestedByUserId;
	}

	public void setRequestedByUserId(String v) {
		requestedByUserId = v;
	}

	public String getAssignedBySpId() {
		return assignedBySpId;
	}

	public void setAssignedBySpId(String v) {
		assignedBySpId = v;
	}

	public String getSpRemarks() {
		return spRemarks;
	}

	public void setSpRemarks(String v) {
		spRemarks = v;
	}
}
