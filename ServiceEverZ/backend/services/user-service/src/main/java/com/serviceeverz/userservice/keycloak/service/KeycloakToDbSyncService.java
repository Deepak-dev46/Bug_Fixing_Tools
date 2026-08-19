package com.serviceeverz.userservice.keycloak.service;

import com.serviceeverz.userservice.organization.entity.DepartmentEntity;
import com.serviceeverz.userservice.organization.entity.DesignationEntity;
import com.serviceeverz.userservice.organization.repository.DepartmentRepository;
import com.serviceeverz.userservice.organization.repository.DesignationRepository;
import com.serviceeverz.userservice.shared.enums.UserStatus;
import com.serviceeverz.userservice.usermanagement.entity.User;
import com.serviceeverz.userservice.usermanagement.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import com.serviceeverz.userservice.event.UserEventPublisher;
import com.serviceeverz.userservice.client.RoleServiceClient;
import com.serviceeverz.userservice.client.dto.AssignRoleRequest;

import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Reverse direction: Keycloak → DB.
 *
 * If someone is created directly in Keycloak (admin console, or any other
 * app pointed at the same realm) and doesn't exist yet in our `users`
 * table, this pulls them in.
 *
 * Since Keycloak-origin users don't come with a department/designation/
 * employeeId (those are our app's concepts, not Keycloak's), new rows get
 * placeholder "Unassigned" department/designation and an auto-generated
 * employeeId. Update those from the app afterwards.
 *
 * Auth stays with Keycloak - passwordHash here is just a random unusable
 * value to satisfy the NOT NULL column, never used to log in.
 */
@Service
public class KeycloakToDbSyncService {

    private static final Logger log = LoggerFactory.getLogger(KeycloakToDbSyncService.class);
    private static final String UNASSIGNED_DEPARTMENT = "Unassigned";
    private static final String UNASSIGNED_DESIGNATION = "Unassigned";
    private static final long EMPLOYEE_ID_RANGE_START = 900000L; // keep away from real employeeIds

    private final KeycloakAdminService keycloakAdminService;
    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserEventPublisher eventPublisher;
    private final RoleServiceClient roleServiceClient;
    private final SecureRandom secureRandom = new SecureRandom();

    public KeycloakToDbSyncService(
            KeycloakAdminService keycloakAdminService,
            UserRepository userRepository,
            DepartmentRepository departmentRepository,
            DesignationRepository designationRepository,
            PasswordEncoder passwordEncoder,
            UserEventPublisher eventPublisher,
            RoleServiceClient roleServiceClient
    ) {
        this.keycloakAdminService = keycloakAdminService;
        this.userRepository = userRepository;
        this.departmentRepository = departmentRepository;
        this.designationRepository = designationRepository;
        this.passwordEncoder = passwordEncoder;
        this.eventPublisher = eventPublisher;
        this.roleServiceClient = roleServiceClient;
    }

    /** Runs automatically. Interval configurable via keycloak.reverse-sync.interval-ms (default 5 min). */
    @Scheduled(fixedDelayString = "${keycloak.reverse-sync.interval-ms:300000}")
    public void scheduledSync() {
        Map<String, Object> result = syncNow();
        log.info("Scheduled Keycloak->DB sync: {}", result);
    }

    /** Manual/on-demand trigger (used by KeycloakSyncController). */
    public Map<String, Object> syncNow() {
        List<Map<String, Object>> keycloakUsers = keycloakAdminService.fetchAllUsers();

        int created = 0;
        int skipped = 0;
        int failed = 0;

        for (Map<String, Object> kcUser : keycloakUsers) {
            Object emailObj = kcUser.getOrDefault("email", kcUser.get("username"));
            if (emailObj == null) {
                failed++;
                continue;
            }
            String email = emailObj.toString();

            try {
                if (userRepository.findByEmail(email).isPresent()) {
                    skipped++;
                    continue;
                }
                createDbUserFromKeycloak(kcUser, email);
                created++;
                log.info("Reverse-synced Keycloak user into DB: {}", email);
            } catch (Exception ex) {
                failed++;
                log.error("Failed to reverse-sync Keycloak user {}: {}", email, ex.getMessage());
            }
        }

        return Map.of(
                "totalKeycloakUsers", keycloakUsers.size(),
                "createdInDb", created,
                "alreadyInDb", skipped,
                "failed", failed
        );
    }

    private void createDbUserFromKeycloak(Map<String, Object> kcUser, String email) {
        DepartmentEntity department = getOrCreateUnassignedDepartment();
        DesignationEntity designation = getOrCreateUnassignedDesignation(department);

        User user = new User();
        user.setEmail(email);
        user.setFirstName(str(kcUser.get("firstName"), "Unknown"));
        user.setLastName(str(kcUser.get("lastName"), ""));
        user.setEmployeeId(generateEmployeeId());
        user.setDepartment(department);
        user.setDesignation(designation);
        user.setStatus(UserStatus.PENDINGACTIVATION);
        user.setFirstLogin(true);
        user.setTemporary(false);
        // Use Keycloak internal id as DB id when available.
        Object kcId = kcUser.get("id");
        user.setId(kcId != null ? kcId.toString() : UUID.randomUUID().toString());
        // Auth is handled by Keycloak - this hash is never used to log in.
        user.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));

        userRepository.save(user);

        // Publish USER_CREATED so role-service can initialize default mappings.
        try {
            eventPublisher.publishUserCreated(user);
        } catch (Exception ex) {
            log.warn("Failed to publish USER_CREATED event for {}: {}", email, ex.getMessage());
        }

        // Map Keycloak realm roles -> role-service role mappings (best-effort).
        try {
            List<String> kcRoles = keycloakAdminService.fetchUserRealmRoles(email);
            if (kcRoles != null && !kcRoles.isEmpty()) {
                List<Map<String, Object>> roles = roleServiceClient.getAllRoles();
                java.util.Map<String, Long> nameToId = new java.util.HashMap<>();
                for (Map<String, Object> r : roles) {
                    Object name = r.get("name");
                    Object id = r.get("id");
                    if (name != null && id != null) {
                        nameToId.put(name.toString().toUpperCase(), Long.valueOf(String.valueOf(id)));
                    }
                }

                for (String roleName : kcRoles) {
                    Long roleId = nameToId.get(roleName.toUpperCase());
                    if (roleId != null) {
                        try {
                            roleServiceClient.assignRoleToUser(new AssignRoleRequest(user.getId(), roleId));
                        } catch (Exception ex) {
                            log.warn("Failed to assign role {} to user {}: {}", roleName, email, ex.getMessage());
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Reverse role-sync failed for {}: {}", email, ex.getMessage());
        }
    }

    private DepartmentEntity getOrCreateUnassignedDepartment() {
        return departmentRepository.findAll().stream()
                .filter(d -> UNASSIGNED_DEPARTMENT.equalsIgnoreCase(d.getName()))
                .findFirst()
                .orElseGet(() -> {
                    DepartmentEntity d = new DepartmentEntity();
                    d.setName(UNASSIGNED_DEPARTMENT);
                    d.setActive(true);
                    return departmentRepository.save(d);
                });
    }

    private DesignationEntity getOrCreateUnassignedDesignation(DepartmentEntity department) {
        return designationRepository.findAll().stream()
                .filter(d -> UNASSIGNED_DESIGNATION.equalsIgnoreCase(d.getName())
                        && d.getDepartment().getId().equals(department.getId()))
                .findFirst()
                .orElseGet(() -> {
                    DesignationEntity d = new DesignationEntity();
                    d.setName(UNASSIGNED_DESIGNATION);
                    d.setDepartment(department);
                    d.setActive(true);
                    return designationRepository.save(d);
                });
    }

    private String generateEmployeeId() {
        String candidate;
        do {
            candidate = EMPLOYEE_ID_RANGE_START + secureRandom.nextInt(100000)+"";
        } while (userRepository.existsByEmployeeId(candidate)); // collision guard
        return candidate;
    }

    private String str(Object o, String fallback) {
        return o == null ? fallback : o.toString();
    }
}
