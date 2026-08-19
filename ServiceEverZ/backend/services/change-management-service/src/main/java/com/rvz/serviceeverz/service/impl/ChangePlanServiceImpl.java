package com.rvz.serviceeverz.service.impl;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rvz.serviceeverz.dto.request.CreateChangePlanRequest;
import com.rvz.serviceeverz.dto.request.ManagerDecisionRequest;
import com.rvz.serviceeverz.dto.request.ManualOverrideDecisionRequest;
import com.rvz.serviceeverz.dto.request.UpdateChangePlanRequest;
import com.rvz.serviceeverz.dto.response.ChangeAuditLogResponse;
import com.rvz.serviceeverz.dto.response.ChangePlanResponse;
import com.rvz.serviceeverz.dto.response.UserEmailResponse;
import com.rvz.serviceeverz.entity.ChangeAuditLog;
import com.rvz.serviceeverz.entity.ChangePlan;
import com.rvz.serviceeverz.enums.ChangeStatus;
import com.rvz.serviceeverz.exception.ChangeManagementException;
import com.rvz.serviceeverz.feign.UserServiceClient;
import com.rvz.serviceeverz.repository.ChangeAuditLogRepository;
import com.rvz.serviceeverz.repository.ChangePlanRepository;
import com.rvz.serviceeverz.service.ChangePlanService;
import com.rvz.serviceeverz.service.EmailComposerService;
import com.rvz.serviceeverz.workflow.WorkflowEngineService;

/**
 * Use case #31 — Change Advisory Board (CAB) Process.
 *
 * The SP/manager-facing REST operations (submit, decision, freeze-conflict resolution,
 * implement, close) each signal the jBPM "cabProcess" instance for this plan
 * (see WorkflowEngineService) and then persist whatever ChangeStatus that transition maps
 * to. The process — not a chain of manual if/else branches — now owns the state machine
 * and the Freeze-Window Conflict Check decision node in particular.
 */
@Service
public class ChangePlanServiceImpl implements ChangePlanService {

    private final ChangePlanRepository changePlanRepository;
    private final ChangeAuditLogRepository auditLogRepository;
    private final EmailComposerService emailComposerService;
    private final UserServiceClient userServiceClient;
    private final WorkflowEngineService workflowEngineService;

    @Value("${notification.manager.user-id}")
    private String notificationManagerUserId;

    public ChangePlanServiceImpl(ChangePlanRepository changePlanRepository,
                                  ChangeAuditLogRepository auditLogRepository,
                                  EmailComposerService emailComposerService,
                                  UserServiceClient userServiceClient,
                                  WorkflowEngineService workflowEngineService) {
        this.changePlanRepository = changePlanRepository;
        this.auditLogRepository = auditLogRepository;
        this.emailComposerService = emailComposerService;
        this.userServiceClient = userServiceClient;
        this.workflowEngineService = workflowEngineService;
    }

    @Override
    @Transactional
    public ChangePlanResponse createChangePlan(CreateChangePlanRequest req) {
        final int maxAttempts = 5;
        ChangePlan saved = null;
        for (int attempt = 1; attempt <= maxAttempts && saved == null; attempt++) {
            ChangePlan plan = new ChangePlan();
            plan.setChangeNumber(generateChangeNumber());
            plan.setTitle(req.getTitle());
            plan.setDescription(req.getDescription());
            plan.setChangeType(req.getChangeType());
            plan.setPriority(req.getPriority());
            plan.setStatus(ChangeStatus.DRAFT);
            plan.setPlannedStartTime(req.getPlannedStartTime());
            plan.setPlannedEndTime(req.getPlannedEndTime());
            plan.setCreatedBySpId(req.getCreatedBySpId());
            plan.setRevisionCount(0);
            try {
                saved = changePlanRepository.saveAndFlush(plan);
            } catch (DataIntegrityViolationException ex) {
                if (attempt == maxAttempts) {
                    throw new ChangeManagementException("Failed to generate a unique change number, please try again.");
                }
                // Another request took this change number first (race on generateChangeNumber) — retry.
            }
        }
        addAuditLog(saved, null, ChangeStatus.DRAFT, req.getCreatedBySpId(), "SP", "Change plan created as DRAFT");
        return toResponse(saved);
    }

    @Override
    @Transactional
    public ChangePlanResponse updateChangePlan(Long id, UpdateChangePlanRequest req) {
        ChangePlan plan = findById(id);
        if (plan.getStatus() != ChangeStatus.DRAFT && plan.getStatus() != ChangeStatus.REVISION_REQUESTED) {
            throw new ChangeManagementException("Cannot edit plan in status: " + plan.getStatus() + ". Only DRAFT or REVISION_REQUESTED allowed.");
        }
        if (req.getTitle() != null)            plan.setTitle(req.getTitle());
        if (req.getDescription() != null)      plan.setDescription(req.getDescription());
        if (req.getChangeType() != null)       plan.setChangeType(req.getChangeType());
        if (req.getPriority() != null)         plan.setPriority(req.getPriority());
        if (req.getPlannedStartTime() != null) plan.setPlannedStartTime(req.getPlannedStartTime());
        if (req.getPlannedEndTime() != null)   plan.setPlannedEndTime(req.getPlannedEndTime());
        return toResponse(changePlanRepository.save(plan));
    }

    @Override
    @Transactional
    public void deleteChangePlan(Long id) {
        ChangePlan plan = findById(id);
        if (plan.getStatus() != ChangeStatus.DRAFT) {
            throw new ChangeManagementException("Only DRAFT plans can be deleted. Current: " + plan.getStatus());
        }
        changePlanRepository.delete(plan);
    }

    @Override
    @Transactional
    public ChangePlanResponse submitForApproval(Long id, String spId) {
        ChangePlan plan = findById(id);
        if (plan.getStatus() != ChangeStatus.DRAFT && plan.getStatus() != ChangeStatus.REVISION_REQUESTED) {
            throw new ChangeManagementException("Cannot submit plan with status: " + plan.getStatus());
        }
        ChangeStatus prev = plan.getStatus();
        if (prev == ChangeStatus.REVISION_REQUESTED) {
            plan.setRevisionCount(plan.getRevisionCount() + 1);
        }
        plan.setStatus(ChangeStatus.PENDING_APPROVAL);
        plan.setSubmittedAt(LocalDateTime.now());
        ChangePlan saved = changePlanRepository.save(plan);

        Map<String, Object> params = new HashMap<>();
        params.put("changePlanId", saved.getId());
        long processInstanceId = workflowEngineService.startProcess(
            WorkflowEngineService.CAB_PROCESS_ID, correlationKey(saved.getId()), params);
        saved.setProcessInstanceId(processInstanceId);
        saved = changePlanRepository.save(saved);

        String note = "Submitted for approval" + (plan.getRevisionCount() > 0 ? " (Revision #" + plan.getRevisionCount() + ")" : "");
        addAuditLog(saved, prev, ChangeStatus.PENDING_APPROVAL, spId, "SP", note);
        notifyManagerOfSubmission(saved, spId);
        return toResponse(saved);
    }

    private void notifyManagerOfSubmission(ChangePlan plan, String spId) {
        try {
            UserEmailResponse manager = userServiceClient.getUserById(notificationManagerUserId).getData();
            if (manager == null || manager.getEmail() == null || manager.getEmail().isBlank()) {
                return;
            }
            UserEmailResponse sp = userServiceClient.getUserById(spId).getData();
            String spName = (sp != null && sp.getFullName() != null) ? sp.getFullName() : "A Support Personnel";
            emailComposerService.sendChangeRequestToManager(manager.getEmail(), manager.getFullName(), plan, spName);
        } catch (Exception ex) {
            // Best-effort: a failed lookup/notification should not block the submission.
        }
    }

    @Override
    @Transactional
    public ChangePlanResponse makeDecision(Long id, ManagerDecisionRequest req) {
        ChangePlan plan = findById(id);
        if (plan.getStatus() != ChangeStatus.PENDING_APPROVAL) {
            throw new ChangeManagementException("Decision only allowed on PENDING_APPROVAL plans. Current: " + plan.getStatus());
        }
        if (req.getDecision() != ChangeStatus.APPROVED
                && req.getDecision() != ChangeStatus.REJECTED
                && req.getDecision() != ChangeStatus.REVISION_REQUESTED) {
            throw new ChangeManagementException("Invalid decision. Allowed: APPROVED, REJECTED, REVISION_REQUESTED");
        }
        if ((req.getDecision() == ChangeStatus.REJECTED || req.getDecision() == ChangeStatus.REVISION_REQUESTED)
                && (req.getComment() == null || req.getComment().isBlank())) {
            throw new ChangeManagementException("A comment/reason is required when rejecting or requesting revision.");
        }

        ChangeStatus prev = plan.getStatus();
        String correlationKey = correlationKey(plan.getId());

        // Signal the "ManagerReview" node. If APPROVED, the process automatically runs the
        // FreezeConflictCheck decision node and lands either at "Implement" (no conflict) or
        // parks at "ManualOverride" (conflict) before this call returns.
        workflowEngineService.signal(correlationKey, "ManagerReview",
            Map.of("decision", req.getDecision().name()));

        ChangeStatus newStatus;
        if (req.getDecision() == ChangeStatus.REJECTED) {
            newStatus = ChangeStatus.REJECTED;
        } else if (req.getDecision() == ChangeStatus.REVISION_REQUESTED) {
            newStatus = ChangeStatus.REVISION_REQUESTED;
        } else if (workflowEngineService.isWaitingAt(correlationKey, "ManualOverride")) {
            newStatus = ChangeStatus.FREEZE_CONFLICT;
        } else {
            newStatus = ChangeStatus.APPROVED;
        }

        plan.setStatus(newStatus);
        plan.setManagerComment(req.getComment());
        plan.setDecisionAt(LocalDateTime.now());
        ChangePlan saved = changePlanRepository.save(plan);
        addAuditLog(saved, prev, newStatus, req.getManagerId(), "ITSM_MANAGER", req.getComment());

        UserEmailResponse spInfo = userServiceClient.getUserById(plan.getCreatedBySpId()).getData();
        String spEmail = spInfo != null ? spInfo.getEmail() : null;
        String spName = spInfo != null ? spInfo.getFullName() : null;

        switch (newStatus) {
            case APPROVED:
                emailComposerService.sendApprovalNotificationToSp(spEmail, spName, saved);
                List<UserEmailResponse> allUsers = userServiceClient.getAllUsers().getData();
                List<String> allEmails = (allUsers != null ? allUsers.stream() : java.util.stream.Stream.<UserEmailResponse>empty())
                    .filter(u -> u.getEmail() != null && !u.getEmail().isBlank())
                    .map(UserEmailResponse::getEmail)
                    .collect(Collectors.toList());
                emailComposerService.sendMaintenanceNotificationToAllUsers(allEmails, saved);
                break;
            case REJECTED:
                emailComposerService.sendRejectionNotificationToSp(spEmail, spName, saved);
                break;
            case REVISION_REQUESTED:
                emailComposerService.sendRevisionRequestedToSp(spEmail, spName, saved);
                break;
            case FREEZE_CONFLICT:
                // Approved by the manager but blocked by an overlapping freeze window; a manual
                // override decision is required before implementation can proceed. No broadcast
                // email yet — the change is not actually approved-to-run until that's resolved.
                break;
            default:
                break;
        }
        return toResponse(saved);
    }

    @Override
    @Transactional
    public ChangePlanResponse resolveFreezeConflict(Long id, ManualOverrideDecisionRequest req) {
        ChangePlan plan = findById(id);
        if (plan.getStatus() != ChangeStatus.FREEZE_CONFLICT) {
            throw new ChangeManagementException("Manual override only allowed on FREEZE_CONFLICT plans. Current: " + plan.getStatus());
        }
        String correlationKey = correlationKey(plan.getId());
        boolean proceed = Boolean.TRUE.equals(req.getProceed());
        workflowEngineService.signal(correlationKey, "ManualOverride", Map.of("overrideProceed", proceed));

        ChangeStatus prev = plan.getStatus();
        ChangeStatus newStatus = proceed ? ChangeStatus.APPROVED : ChangeStatus.CANCELLED;
        plan.setStatus(newStatus);
        plan.setManagerComment(req.getComment());
        ChangePlan saved = changePlanRepository.save(plan);
        addAuditLog(saved, prev, newStatus, req.getManagerId(), "ITSM_MANAGER",
            (proceed ? "Manual override — proceeding despite freeze window conflict: " : "Manual override — cancelled due to freeze window conflict: ")
                + (req.getComment() != null ? req.getComment() : ""));

        UserEmailResponse spInfo = userServiceClient.getUserById(plan.getCreatedBySpId()).getData();
        String spEmail = spInfo != null ? spInfo.getEmail() : null;
        String spName = spInfo != null ? spInfo.getFullName() : null;
        if (proceed) {
            emailComposerService.sendApprovalNotificationToSp(spEmail, spName, saved);
        } else {
            emailComposerService.sendRejectionNotificationToSp(spEmail, spName, saved);
        }
        return toResponse(saved);
    }

    @Override
    @Transactional
    public ChangePlanResponse markImplemented(Long id, String actorId) {
        ChangePlan plan = findById(id);
        if (plan.getStatus() != ChangeStatus.APPROVED) {
            throw new ChangeManagementException("Only APPROVED plans can be marked as implemented. Current: " + plan.getStatus());
        }
        String correlationKey = correlationKey(plan.getId());
        workflowEngineService.signal(correlationKey, "Implement", Map.of());

        ChangeStatus prev = plan.getStatus();
        plan.setStatus(ChangeStatus.IMPLEMENTED);
        ChangePlan saved = changePlanRepository.save(plan);
        addAuditLog(saved, prev, ChangeStatus.IMPLEMENTED, actorId, "SP", "Implementation completed");
        return toResponse(saved);
    }

    @Override
    @Transactional
    public ChangePlanResponse closeChange(Long id, String actorId, String comment) {
        ChangePlan plan = findById(id);
        if (plan.getStatus() != ChangeStatus.IMPLEMENTED) {
            throw new ChangeManagementException("Only IMPLEMENTED plans can be closed. Current: " + plan.getStatus());
        }
        String correlationKey = correlationKey(plan.getId());
        workflowEngineService.signal(correlationKey, "Close", Map.of());

        ChangeStatus prev = plan.getStatus();
        plan.setStatus(ChangeStatus.CLOSED);
        ChangePlan saved = changePlanRepository.save(plan);
        addAuditLog(saved, prev, ChangeStatus.CLOSED, actorId, "ITSM_MANAGER",
            comment != null ? comment : "Change closed");
        return toResponse(saved);
    }

    @Override public ChangePlanResponse getChangePlanById(Long id) { return toResponse(findById(id)); }
    @Override public List<ChangePlanResponse> getAllChangePlans() { return changePlanRepository.findAll().stream().map(this::toResponse).collect(Collectors.toList()); }
    @Override public List<ChangePlanResponse> getChangePlansBySpId(String spId) { return changePlanRepository.findAllByCreatedBySpId(spId).stream().map(this::toResponse).collect(Collectors.toList()); }
    @Override public List<ChangePlanResponse> getChangePlansByStatus(ChangeStatus status) { return changePlanRepository.findAllByStatus(status).stream().map(this::toResponse).collect(Collectors.toList()); }
    @Override public List<ChangeAuditLogResponse> getAuditLogs(Long changePlanId) {
        findById(changePlanId);
        return auditLogRepository.findAllByChangePlanIdOrderByPerformedAtAsc(changePlanId).stream().map(this::toAuditResponse).collect(Collectors.toList());
    }

    private ChangePlan findById(Long id) {
        return changePlanRepository.findById(id).orElseThrow(() -> new ChangeManagementException("Change plan not found: " + id));
    }

    private static String correlationKey(Long changePlanId) {
        return "CHANGE-" + changePlanId;
    }

    private void addAuditLog(ChangePlan plan, ChangeStatus from, ChangeStatus to, String userId, String role, String comment) {
        ChangeAuditLog log = new ChangeAuditLog();
        log.setChangePlan(plan);
        log.setFromStatus(from != null ? from : to);
        log.setToStatus(to);
        log.setPerformedByUserId(userId);
        log.setPerformedByRole(role);
        log.setComment(comment);
        auditLogRepository.save(log);
    }

    private String generateChangeNumber() {
        String datePart = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        String prefix = "CHG-" + datePart + "-";
        List<ChangePlan> todaysPlans = changePlanRepository.findAllByChangeNumberStartingWithOrderByChangeNumberDesc(prefix);
        int next = 1;
        if (!todaysPlans.isEmpty()) {
            String lastNumber = todaysPlans.get(0).getChangeNumber();
            try {
                next = Integer.parseInt(lastNumber.substring(prefix.length())) + 1;
            } catch (NumberFormatException | IndexOutOfBoundsException ex) {
                next = todaysPlans.size() + 1;
            }
        }
        return String.format("%s%03d", prefix, next);
    }

    private ChangePlanResponse toResponse(ChangePlan p) {
        ChangePlanResponse r = new ChangePlanResponse();
        r.setId(p.getId());
        r.setChangeNumber(p.getChangeNumber());
        r.setTitle(p.getTitle());
        r.setDescription(p.getDescription());
        r.setChangeType(p.getChangeType());
        r.setPriority(p.getPriority());
        r.setStatus(p.getStatus());
        r.setPlannedStartTime(p.getPlannedStartTime());
        r.setPlannedEndTime(p.getPlannedEndTime());
        r.setSubmittedAt(p.getSubmittedAt());
        r.setDecisionAt(p.getDecisionAt());
        r.setManagerComment(p.getManagerComment());
        r.setRevisionCount(p.getRevisionCount());
        r.setCreatedAt(p.getCreatedAt());
        r.setUpdatedAt(p.getUpdatedAt());
        r.setCreatedBySpId(p.getCreatedBySpId());

        try {
            UserEmailResponse spInfo = userServiceClient.getUserById(p.getCreatedBySpId()).getData();
            if (spInfo != null) {
                r.setCreatedBySpName(spInfo.getFullName());
                r.setCreatedBySpEmail(spInfo.getEmail());
            }
        } catch (Exception ex) {
            r.setCreatedBySpName(null);
            r.setCreatedBySpEmail(null);
        }

        return r;
    }

    private ChangeAuditLogResponse toAuditResponse(ChangeAuditLog l) {
        ChangeAuditLogResponse r = new ChangeAuditLogResponse();
        r.setId(l.getId());
        r.setFromStatus(l.getFromStatus());
        r.setToStatus(l.getToStatus());
        r.setPerformedByUserId(l.getPerformedByUserId());
        r.setPerformedByRole(l.getPerformedByRole());
        r.setComment(l.getComment());
        r.setPerformedAt(l.getPerformedAt());

        try {
            UserEmailResponse userInfo = userServiceClient.getUserById(l.getPerformedByUserId()).getData();
            if (userInfo != null) {
                r.setPerformedByUserName(userInfo.getFullName());
            }
        } catch (Exception ex) {
            r.setPerformedByUserName(null);
        }

        return r;
    }
}
