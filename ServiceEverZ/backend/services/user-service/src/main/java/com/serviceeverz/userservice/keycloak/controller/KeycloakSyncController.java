package com.serviceeverz.userservice.keycloak.controller;
 
import com.serviceeverz.userservice.client.RoleServiceClient;
import com.serviceeverz.userservice.keycloak.dto.KeycloakSyncResult;
import com.serviceeverz.userservice.keycloak.service.KeycloakAdminService;
import com.serviceeverz.userservice.keycloak.service.KeycloakToDbSyncService;
import com.serviceeverz.userservice.shared.exception.ResourceNotFoundException;
import com.serviceeverz.userservice.usermanagement.entity.User;
import com.serviceeverz.userservice.usermanagement.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
 
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
 
/**
 * One-time (but safely repeatable) migration of existing DB users into
 * Keycloak. Already-migrated users are skipped (see
 * KeycloakAdminService#userExists). Each user gets a random temporary
 * password and is forced to reset it (UPDATE_PASSWORD) on first Keycloak
 * login, since the original DB password hash can't be reversed.
 *
 * Trigger: POST /api/v1/internal/keycloak/migrate-users
 * (permitAll under /api/v1/internal/** in SecurityConfig — keep this
 * behind your API gateway / internal network only.)
 */
@RestController
@RequestMapping("/api/v1/internal/keycloak")
public class KeycloakSyncController {
 
    private static final Logger log = LoggerFactory.getLogger(KeycloakSyncController.class);
    private static final String TEMP_PW_CHARS =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789@#$!";
    private final SecureRandom random = new SecureRandom();
 
    private final UserRepository userRepository;
    private final KeycloakAdminService keycloakAdminService;
    private final KeycloakToDbSyncService keycloakToDbSyncService;
    private final RoleServiceClient roleServiceClient;
 
    public KeycloakSyncController(
            UserRepository userRepository,
            KeycloakAdminService keycloakAdminService,
            KeycloakToDbSyncService keycloakToDbSyncService,
            RoleServiceClient roleServiceClient
    ) {
        this.userRepository = userRepository;
        this.keycloakAdminService = keycloakAdminService;
        this.keycloakToDbSyncService = keycloakToDbSyncService;
        this.roleServiceClient = roleServiceClient;
    }
 
    /**
     * Reverse direction: pulls any Keycloak user that's missing from our DB
     * and creates it here (placeholder department/designation/employeeId -
     * update from the app afterwards). Also runs automatically every 5 min
     * (see KeycloakToDbSyncService.scheduledSync).
     */
    @PostMapping("/sync-from-keycloak")
    public Map<String, Object> syncFromKeycloak() {
        return keycloakToDbSyncService.syncNow();
    }
 
    /**
     * Re-pushes a single user's CURRENT role-service roles onto their
     * existing Keycloak account.
     *
     * Why this exists: creating a user (see UserServiceImpl.createUser)
     * syncs roles to Keycloak once, at creation time — but no role is
     * assigned yet at that point (role assignment is a separate admin
     * step), so that first sync is always a no-op. Nothing was pushing
     * the role to Keycloak after that, so a brand-new user could log in
     * and reset their temp password fine, but got Access Denied
     * afterwards because their Keycloak token had zero realm roles.
     * role-service now calls this endpoint right after it saves/removes
     * a role mapping (see role-service UserRoleMappingServiceImpl).
     */
    @PostMapping("/sync-roles/{userId}")
    public Map<String, Object> syncRolesForUser(@PathVariable String userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
 
        List<String> roles = roleServiceClient.getRolesForUser(userId);
        keycloakAdminService.assignRealmRoles(user.getEmail(), roles);
 
        log.info("Synced roles {} -> Keycloak user {} (userId={})", roles, user.getEmail(), userId);
        return Map.of("userId", userId, "email", user.getEmail(), "roles", roles);
    }
 
    @PostMapping("/migrate-users")
    public Map<String, Object> migrateUsers() {
        List<User> users = userRepository.findAll();
        log.info("Starting Keycloak migration for {} DB users", users.size());
 
        List<KeycloakSyncResult> results = users.stream()
                .map(user -> {
                    KeycloakSyncResult result = keycloakAdminService.createUser(user, generateTempPassword());
                    try {
                        List<String> roles = roleServiceClient.getRolesForUser(user.getId());
                        keycloakAdminService.assignRealmRoles(user.getEmail(), roles);
                    } catch (Exception ex) {
                        log.error("Role sync failed for {}: {}", user.getEmail(), ex.getMessage());
                    }
                    return result;
                })
                .collect(Collectors.toList());
 
        long created = results.stream().filter(r -> r.getStatus() == KeycloakSyncResult.Status.CREATED).count();
        long skipped = results.stream().filter(r -> r.getStatus() == KeycloakSyncResult.Status.ALREADY_EXISTS).count();
        long failed = results.stream().filter(r -> r.getStatus() == KeycloakSyncResult.Status.FAILED).count();
 
        List<Map<String, String>> failedDetails = results.stream()
                .filter(r -> r.getStatus() == KeycloakSyncResult.Status.FAILED)
                .map(r -> Map.of("email", r.getEmail(), "reason", String.valueOf(r.getMessage())))
                .collect(Collectors.toList());
 
        log.info("Keycloak migration done: {} created, {} skipped, {} failed", created, skipped, failed);
 
        return Map.of(
                "totalUsers", users.size(),
                "created", created,
                "alreadyInKeycloak", skipped,
                "failed", failed,
                "failedDetails", failedDetails
        );
    }
 
    private String generateTempPassword() {
        // Same fix as UserServiceImpl#generateTempPassword: guarantee at least one
        // char from each class Keycloak's password policy requires (digits(1),
        // lowerCase(1), upperCase(1), specialChars(1)) instead of pure random pick,
        // which was producing digit-less passwords -> invalidPasswordMinDigitsMessage
        // -> Keycloak user creation silently failing -> LOGIN_ERROR user_not_found.
        String upper = "ABCDEFGHJKLMNPQRSTUVWXYZ";
        String lower = "abcdefghjkmnpqrstuvwxyz";
        String digits = "23456789";
        String special = "@#$!";

        List<Character> chars = new ArrayList<>();
        chars.add(upper.charAt(random.nextInt(upper.length())));
        chars.add(lower.charAt(random.nextInt(lower.length())));
        chars.add(digits.charAt(random.nextInt(digits.length())));
        chars.add(special.charAt(random.nextInt(special.length())));

        for (int i = chars.size(); i < 12; i++) {
            chars.add(TEMP_PW_CHARS.charAt(random.nextInt(TEMP_PW_CHARS.length())));
        }
        Collections.shuffle(chars, random);

        StringBuilder sb = new StringBuilder(chars.size());
        for (char c : chars) {
            sb.append(c);
        }
        return sb.toString();
    }
}
 