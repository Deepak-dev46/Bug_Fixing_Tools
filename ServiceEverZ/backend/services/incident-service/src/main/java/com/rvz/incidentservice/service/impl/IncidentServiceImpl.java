package com.rvz.incidentservice.service.impl;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.rvz.incidentservice.client.AssignmentClient;
import com.rvz.incidentservice.client.MasterDataClient;
import com.rvz.incidentservice.dto.ApiResponse;
import com.rvz.incidentservice.dto.request.CreateIncidentRequest;
import com.rvz.incidentservice.dto.request.TriggerAssignmentRequest;
import com.rvz.incidentservice.dto.request.UpdateIncidentRequest;
import com.rvz.incidentservice.dto.response.AssignmentResponse;
import com.rvz.incidentservice.dto.response.IncidentResponse;
import com.rvz.incidentservice.entity.Incident;
import com.rvz.incidentservice.entity.IncidentAttachment;
import com.rvz.incidentservice.exception.IncidentException;
import com.rvz.incidentservice.exception.ResourceNotFoundException;
import com.rvz.incidentservice.repository.IncidentAttachmentRepository;
import com.rvz.incidentservice.repository.IncidentRepository;
import com.rvz.incidentservice.service.IncidentService;

@Service 
public class IncidentServiceImpl implements IncidentService {

    private final IncidentRepository incidentRepository;
    private final MasterDataClient   masterDataClient;
    private final AssignmentClient   assignmentClient;
    private final IncidentAttachmentRepository attachmentRepository;
    public IncidentServiceImpl(IncidentRepository incidentRepository,
                               MasterDataClient masterDataClient,
                               AssignmentClient assignmentClient,
                               IncidentAttachmentRepository attachmentRepository) {
        this.incidentRepository = incidentRepository;
        this.masterDataClient   = masterDataClient;
        this.assignmentClient   = assignmentClient;
        this.attachmentRepository =attachmentRepository;
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  CREATE
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    public IncidentResponse createIncident(CreateIncidentRequest request) {

        Incident incident = new Incident();

        // Identifiers
        incident.setTicketNumber(generateIncidentNumber());
        incident.setTicketType("Incident");

        // Requester
        incident.setUserId(request.getUserId());
        incident.setRequesterName(request.getRequesterName());
        incident.setEmail(request.getEmail());

        // Classification
        incident.setCategoryId(request.getCategoryId());
        incident.setSubCategoryId(request.getSubCategoryId());

        // Core
        incident.setSubject(request.getSubject());
        incident.setDescription(request.getDescription());
        incident.setStatus("New");                   // always New on creation
        incident.setPriority(request.getPriority());

        // Incident-specific
        incident.setBreachByUser(request.getBreachByUser());
        incident.setOccurredAt(request.getOccurredAt());
        incident.setSource(request.getSource());
        incident.setIncidentLocation(request.getIncidentLocation());
        incident.setOfficeLocation(request.getOfficeLocation());
        incident.setAttachmentPath(request.getAttachmentPath());

        // Audit
        incident.setCreatedAt(LocalDateTime.now());
        incident.setUpdatedAt(LocalDateTime.now());

        // First save — needed to get the DB-generated incidentId before we can
        // call assignment-service (it's keyed by ticketId, which doesn't exist
        // until this row is persisted; the old master-data-service call never
        // needed the id, so this ordering issue didn't exist before).
        Incident saved = incidentRepository.save(incident);

        // Auto-assign via assignment-service (TimeFold). Wrapped in a broad
        // try-catch so an assignment-service failure NEVER prevents the
        // incident from being saved.
        try {
            assignToSupportPersonnel(saved);
            saved.setUpdatedAt(LocalDateTime.now());
            saved = incidentRepository.save(saved);
        } catch (Exception e) {
            // Non-fatal: incident stays with assignedTo = null
            // ITSM manager can assign manually later
        }

        // Enrich transient fields
        try {
            enrichWithMasterData(saved,
                    request.getCategoryName(),
                    request.getSubCategoryName());
        } catch (Exception ignored) {}

        return toResponse(saved);
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  READ
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    public IncidentResponse getIncident(Long incidentId) {
        Incident incident = incidentRepository.findById(incidentId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Incident not found: " + incidentId));
        try { enrichWithMasterData(incident, null, null); } catch (Exception ignored) {}
        return toResponse(incident);
    }

    @Override
    public List<IncidentResponse> getIncidentsByUser(String userId) {
        return incidentRepository.findByUserIdOrderByCreatedAtDesc(userId)
                .stream()
                .map(i -> {
                    try { enrichWithMasterData(i, null, null); } catch (Exception ignored) {}
                    return toResponse(i);
                })
                .collect(Collectors.toList());
    }

    @Override
    public List<IncidentResponse> getIncidentsByAssignee(String assignedTo) {
        return incidentRepository.findByAssignedToOrderByCreatedAtDesc(assignedTo)
                .stream()
                .map(i -> {
                    try { enrichWithMasterData(i, null, null); } catch (Exception ignored) {}
                    return toResponse(i);
                })
                .collect(Collectors.toList());
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  PRIVATE HELPERS
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Auto-assign incident via assignment-service's TimeFold-backed /trigger
     * endpoint — same solver that balances workload and weighs SLA urgency
     * for tickets, now doing it for incidents too, against the same
     * technician pool. No master-data-service call here: assignment-service
     * keeps its own active-support-personnel table (SupportPersonnelCapacity)
     * and doesn't depend on master-data-service either.
     *
     * ticketType="INCIDENT" keeps incident assignments in their own bucket
     * inside assignment-service (it looks up/saves by ticketId+ticketType,
     * so an incident id colliding with a ticket id is never a problem).
     *
     * Non-fatal by design, same as before: any failure (assignment-service
     * down, no eligible technicians, etc.) leaves assignedTo = null and the
     * incident still saves — caller already wraps this in try/catch.
     */
    private void assignToSupportPersonnel(Incident incident) {
        TriggerAssignmentRequest request = new TriggerAssignmentRequest();
        request.setTicketId(incident.getIncidentId());
        request.setTicketType("INCIDENT");
        request.setPriority(incident.getPriority());
        // supportPersonId and assignedByName stay null — this is the auto/TimeFold path.

        ApiResponse<AssignmentResponse> response = assignmentClient.triggerAssignment(request);
        if (response == null || !response.isSuccess() || response.getData() == null) {
            return;
        }

        AssignmentResponse data = response.getData();
        incident.setAssignedTo(data.getSupportPersonId());
        incident.setAssignedToName(data.getSupportPersonName());
    }

    /** Enrich transient category/subcategory names from master-service */
    private void enrichWithMasterData(Incident incident,
                                      String catNameHint,
                                      String subCatNameHint) {
        if (catNameHint != null && !catNameHint.isBlank()) {
            incident.setCategoryName(catNameHint);
        }
        if (subCatNameHint != null && !subCatNameHint.isBlank()) {
            incident.setSubCategoryName(subCatNameHint);
        }

        if (incident.getCategoryName() == null && incident.getCategoryId() != null) {
            try {
                Map<String, Object> cat =
                        masterDataClient.getCategoryById(incident.getCategoryId());
                if (cat != null)
                    incident.setCategoryName(
                            String.valueOf(cat.getOrDefault("categoryName", "")));
            } catch (Exception ignored) {}
        }
        if (incident.getSubCategoryName() == null && incident.getSubCategoryId() != null) {
            try {
                Map<String, Object> sub =
                        masterDataClient.getSubcategoryById(incident.getSubCategoryId());
                if (sub != null)
                    incident.setSubCategoryName(
                            String.valueOf(sub.getOrDefault("subcategoryName", "")));
            } catch (Exception ignored) {}
        }
    }

    private String generateIncidentNumber() {
        return "INC-" + System.currentTimeMillis()
                + ThreadLocalRandom.current().nextInt(100, 999);
    }

    private Long toLong(Object val) {
        if (val == null) return null;
        if (val instanceof Number) return ((Number) val).longValue();
        try { return Long.parseLong(val.toString()); }
        catch (Exception e) { return null; }
    }

    private IncidentResponse toResponse(Incident i) {
        IncidentResponse r = new IncidentResponse();
        r.setIncidentId(i.getIncidentId());
        r.setTicketNumber(i.getTicketNumber());
        r.setTicketType(i.getTicketType());
        r.setUserId(i.getUserId());
        r.setRequesterName(i.getRequesterName());
        r.setEmail(i.getEmail());
        r.setCategoryId(i.getCategoryId());
        r.setSubCategoryId(i.getSubCategoryId());
        r.setCategoryName(i.getCategoryName());
        r.setSubCategoryName(i.getSubCategoryName());
        r.setSubject(i.getSubject());
        r.setDescription(i.getDescription());
        r.setStatus(i.getStatus());
        r.setPriority(i.getPriority());
        r.setBreachByUser(i.getBreachByUser());
        r.setOccurredAt(i.getOccurredAt());
        r.setSource(i.getSource());
        r.setIncidentLocation(i.getIncidentLocation());
        r.setOfficeLocation(i.getOfficeLocation());
        r.setAttachmentPath(i.getAttachmentPath());
        // r.setAssignedTo(i.getAssignedTo());
        // r.setAssignedToName(i.getAssignedToName());
        // r.setCreatedAt(i.getCreatedAt());
        // r.setUpdatedAt(i.getUpdatedAt());
        // return r;

        r.setAssignedTo(i.getAssignedTo());
        r.setAssignedToName(i.getAssignedToName());
        r.setResolutionNotes(i.getResolutionNotes());
        r.setCreatedAt(i.getCreatedAt());
        r.setUpdatedAt(i.getUpdatedAt());
 
        // Load attachments and base64-encode for frontend
        if (i.getIncidentId() != null) {
            try {
                List<IncidentAttachment> atts =
                        attachmentRepository.findAllByIncidentId(i.getIncidentId());
                List<IncidentResponse.AttachmentDto> dtos = atts.stream()
                        .map(a -> {
                            IncidentResponse.AttachmentDto dto = new IncidentResponse.AttachmentDto();
                            dto.setAttachmentID(a.getId());
                            dto.setFilename(a.getFileName());
                            dto.setMimeType(a.getFileType());
                            if (a.getFileData() != null) {
                                dto.setFile(java.util.Base64.getEncoder()
                                        .encodeToString(a.getFileData()));
                            }
                            return dto;
                        })
                        .collect(Collectors.toList());
                r.setAttachments(dtos);
            } catch (Exception ignored) {}
        }
 
        return r;
 
    }

	@Override
public IncidentResponse updateIncident(Long incidentId, UpdateIncidentRequest request) {
    Incident incident = incidentRepository.findById(incidentId)
            .orElseThrow(() -> new ResourceNotFoundException("Incident not found: " + incidentId));
 
    // if ("Closed".equalsIgnoreCase(incident.getStatus())) {
    //     throw new com.rvz.incidentservice.exception.IncidentException("Cannot update a Closed incident");
    // }
 
    if ("CLOSED".equalsIgnoreCase(incident.getStatus())) {
        throw new com.rvz.incidentservice.exception.IncidentException("Cannot update a Closed incident");
    }
    // When resolving: set status to Pending_User_Ack
    if ("Pending_User_Ack".equalsIgnoreCase(request.getStatus()) ||
        "PENDING_USER_ACK".equalsIgnoreCase(request.getStatus())) {
        request.setStatus("PENDING_USER_ACK");
    }
    // Partial update — only set non-null fields
    if (request.getStatus()           != null) incident.setStatus(request.getStatus());
    if (request.getPriority()         != null) incident.setPriority(request.getPriority());
    if (request.getAssignedTo()       != null) {
        // Auto-promote from New → In Progress when assigning
        if ("New".equalsIgnoreCase(incident.getStatus())) {
            incident.setStatus("IN_PROGRESS");
        }
        incident.setAssignedTo(request.getAssignedTo());
    }
    if (request.getAssignedToName()   != null) incident.setAssignedToName(request.getAssignedToName());
    if (request.getBreachByUser()     != null) incident.setBreachByUser(request.getBreachByUser());
    if (request.getIncidentLocation() != null) incident.setIncidentLocation(request.getIncidentLocation());
    if (request.getOfficeLocation()   != null) incident.setOfficeLocation(request.getOfficeLocation());
    if (request.getAttachmentPath()   != null) incident.setAttachmentPath(request.getAttachmentPath());
     
    if (request.getResolutionNotes()  != null) incident.setResolutionNotes(request.getResolutionNotes());


    incident.setUpdatedAt(LocalDateTime.now());
    Incident saved = incidentRepository.save(incident);
 
    try { enrichWithMasterData(saved, null, null); } catch (Exception ignored) {}
 
    return toResponse(saved);
}
 
@Override
public List<IncidentResponse> getAllIncidents() {
    return incidentRepository.findAll()
            .stream()
            .map(i -> {
                try { enrichWithMasterData(i, null, null); } catch (Exception ignored) {}
                return toResponse(i);
            })
            .collect(Collectors.toList());
}

@Override
public void saveAttachment(Long incidentId, MultipartFile file) {
    try {
        IncidentAttachment attachment = attachmentRepository
                .findByIncidentId(incidentId)
                .orElse(new IncidentAttachment());
 
        attachment.setIncidentId(incidentId);
        attachment.setFileName(file.getOriginalFilename());
        attachment.setFileType(file.getContentType());
        attachment.setFileSize(file.getSize());
        attachment.setFileData(file.getBytes());
 
        attachmentRepository.save(attachment);
 
        // Also store filename reference on incident for quick display
        Incident incident = incidentRepository.findById(incidentId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Incident not found: " + incidentId));
        incident.setAttachmentPath(file.getOriginalFilename());
        incident.setUpdatedAt(LocalDateTime.now());
        incidentRepository.save(incident);
 
    } catch (IOException e) {
        throw new IncidentException("Failed to save attachment: " + e.getMessage());
    }
}
 
@Override
public IncidentAttachment getAttachment(Long incidentId) {
    return attachmentRepository.findByIncidentId(incidentId)
            .orElseThrow(() -> new ResourceNotFoundException(
                    "No attachment found for incident: " + incidentId));
}
 

}
