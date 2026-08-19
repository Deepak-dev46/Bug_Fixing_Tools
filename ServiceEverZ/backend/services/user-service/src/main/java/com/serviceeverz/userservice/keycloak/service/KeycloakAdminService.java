package com.serviceeverz.userservice.keycloak.service;

import com.serviceeverz.userservice.keycloak.config.KeycloakProperties;
import com.serviceeverz.userservice.keycloak.dto.KeycloakSyncResult;
import com.serviceeverz.userservice.usermanagement.entity.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.util.List;
import java.util.Map;

/**
 * Talks to the Keycloak Admin REST API using a confidential service-account
 * client (see infra/keycloak/realm-export.json -> "user-service-admin").
 *
 * Used for two things:
 *  1. Creating a Keycloak user right after a new user is created in our DB
 *     (see UserServiceImpl.createUser()).
 *  2. One-time / repeatable migration of existing DB users into Keycloak
 *     (see KeycloakSyncController).
 */
@Service
public class KeycloakAdminService {

    private static final Logger log = LoggerFactory.getLogger(KeycloakAdminService.class);

    private final RestTemplate restTemplate;
    private final KeycloakProperties props;

    public KeycloakAdminService(RestTemplate keycloakRestTemplate, KeycloakProperties props) {
        this.restTemplate = keycloakRestTemplate;
        this.props = props;
    }

    // ── Admin token (client_credentials grant via the service account) ──────

    private String fetchAdminAccessToken() {
        String tokenUrl = props.getServerUrl() + "/realms/" + props.getRealm()
                + "/protocol/openid-connect/token";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", props.getAdminClientId());
        form.add("client_secret", props.getAdminClientSecret());

        HttpEntity<MultiValueMap<String, String>> request = new HttpEntity<>(form, headers);

        ResponseEntity<Map> response = restTemplate.postForEntity(tokenUrl, request, Map.class);
        Object token = response.getBody() != null ? response.getBody().get("access_token") : null;
        if (token == null) {
            throw new IllegalStateException("Keycloak did not return an access_token");
        }
        return token.toString();
    }

    // ── Lookup ────────────────────────────────────────────────────────────

    /** Returns true if a Keycloak user with this exact username/email already exists. */
    public boolean userExists(String email) {
        String adminToken = fetchAdminAccessToken();
        String url = props.getServerUrl() + "/admin/realms/" + props.getRealm()
                + "/users?username=" + email + "&exact=true";

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(adminToken);
        HttpEntity<Void> request = new HttpEntity<>(headers);

        ResponseEntity<List> response = restTemplate.exchange(url, HttpMethod.GET, request, List.class);
        return response.getBody() != null && !response.getBody().isEmpty();
    }

    // ── Fetch all (for reverse sync: Keycloak → DB) ─────────────────────────

    /**
     * Pulls every user from Keycloak (paginated, 100 at a time).
     * Each map has keys like: id, username, email, firstName, lastName, enabled.
     */
    public List<Map<String, Object>> fetchAllUsers() {
        String adminToken = fetchAdminAccessToken();
        List<Map<String, Object>> all = new java.util.ArrayList<>();
        int first = 0;
        int pageSize = 100;

        while (true) {
            String url = props.getServerUrl() + "/admin/realms/" + props.getRealm()
                    + "/users?first=" + first + "&max=" + pageSize;

            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(adminToken);
            HttpEntity<Void> request = new HttpEntity<>(headers);

            ResponseEntity<List> response = restTemplate.exchange(url, HttpMethod.GET, request, List.class);
            List<Map<String, Object>> page = response.getBody();
            if (page == null || page.isEmpty()) {
                break;
            }
            all.addAll(page);
            if (page.size() < pageSize) {
                break;
            }
            first += pageSize;
        }
        return all;
    }

    /** Returns the list of realm role names assigned to a Keycloak user (by email). */
    public List<String> fetchUserRealmRoles(String email) {
        String userId = getUserIdByEmail(email);
        if (userId == null) return List.of();

        String adminToken = fetchAdminAccessToken();
        String url = props.getServerUrl() + "/admin/realms/" + props.getRealm()
                + "/users/" + userId + "/role-mappings/realm";

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(adminToken);
        HttpEntity<Void> request = new HttpEntity<>(headers);

        ResponseEntity<List> response = restTemplate.exchange(url, HttpMethod.GET, request, List.class);
        List<Map<String, Object>> body = response.getBody();
        if (body == null || body.isEmpty()) return List.of();

        return body.stream()
                .map(m -> m.get("name"))
                .filter(java.util.Objects::nonNull)
                .map(Object::toString)
                .collect(java.util.stream.Collectors.toList());
    }

    // ── Role sync (DB role names → Keycloak realm roles) ────────────────────

    /** Looks up the Keycloak internal user id for an email. Returns null if not found. */
    public String getUserIdByEmail(String email) {
        String adminToken = fetchAdminAccessToken();
        String url = props.getServerUrl() + "/admin/realms/" + props.getRealm()
                + "/users?username=" + email + "&exact=true";

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(adminToken);
        HttpEntity<Void> request = new HttpEntity<>(headers);

        ResponseEntity<List> response = restTemplate.exchange(url, HttpMethod.GET, request, List.class);
        List<Map<String, Object>> body = response.getBody();
        if (body == null || body.isEmpty()) {
            return null;
        }
        Object id = body.get(0).get("id");
        return id != null ? id.toString() : null;
    }

    /** Fetches a realm role by name, creating it first if it doesn't exist yet. Returns {id, name}. */
    private Map<String, Object> ensureRealmRole(String roleName) {
        String adminToken = fetchAdminAccessToken();
        String roleUrl = props.getServerUrl() + "/admin/realms/" + props.getRealm() + "/roles/" + roleName;

        HttpHeaders getHeaders = new HttpHeaders();
        getHeaders.setBearerAuth(adminToken);

        try {
            ResponseEntity<Map> existing = restTemplate.exchange(
                    roleUrl, HttpMethod.GET, new HttpEntity<>(getHeaders), Map.class);
            if (existing.getBody() != null) {
                return existing.getBody();
            }
        } catch (RestClientException notFound) {
            // role doesn't exist yet - create it below
        }

        String createUrl = props.getServerUrl() + "/admin/realms/" + props.getRealm() + "/roles";
        HttpHeaders postHeaders = new HttpHeaders();
        postHeaders.setBearerAuth(adminToken);
        postHeaders.setContentType(MediaType.APPLICATION_JSON);

        Map<String, Object> newRole = Map.of("name", roleName);
        restTemplate.postForEntity(createUrl, new HttpEntity<>(newRole, postHeaders), Void.class);
        log.info("Created new Keycloak realm role: {}", roleName);

        ResponseEntity<Map> created = restTemplate.exchange(
                roleUrl, HttpMethod.GET, new HttpEntity<>(getHeaders), Map.class);
        return created.getBody();
    }

    /**
     * Makes the Keycloak user's realm roles match roleNames (adds any missing
     * ones as realm roles - creating the realm role first if needed). Safe to
     * call repeatedly. No-op if the user isn't in Keycloak yet or roleNames is empty.
     */
    public void assignRealmRoles(String email, List<String> roleNames) {
        if (roleNames == null || roleNames.isEmpty()) {
            return;
        }
        try {
            String userId = getUserIdByEmail(email);
            if (userId == null) {
                log.warn("Cannot sync roles - {} not found in Keycloak yet", email);
                return;
            }

            String adminToken = fetchAdminAccessToken();
            List<Map<String, Object>> roleReps = roleNames.stream()
                    .map(this::ensureRealmRole)
                    .filter(java.util.Objects::nonNull)
                    .collect(java.util.stream.Collectors.toList());

            if (roleReps.isEmpty()) {
                return;
            }

            String mappingUrl = props.getServerUrl() + "/admin/realms/" + props.getRealm()
                    + "/users/" + userId + "/role-mappings/realm";

            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(adminToken);
            headers.setContentType(MediaType.APPLICATION_JSON);

            restTemplate.postForEntity(mappingUrl, new HttpEntity<>(roleReps, headers), Void.class);
            log.info("Synced roles {} -> Keycloak user {}", roleNames, email);

        } catch (RestClientException ex) {
            log.error("Failed to sync roles for {}: {}", email, ex.getMessage());
        }
    }

    // ── Create ────────────────────────────────────────────────────────────

    /**
     * Creates the user in Keycloak with a temporary password and
     * UPDATE_PASSWORD required action, so they must set their own password
     * on first Keycloak login. Safe to call repeatedly - skips if the user
     * already exists in Keycloak.
     */
    public KeycloakSyncResult createUser(User user, String tempPassword) {
        try {
            if (userExists(user.getEmail())) {
                log.info("Keycloak user already exists, skipping: {}", user.getEmail());
                return new KeycloakSyncResult(user.getEmail(), KeycloakSyncResult.Status.ALREADY_EXISTS, "Already in Keycloak");
            }

            String adminToken = fetchAdminAccessToken();
            String url = props.getServerUrl() + "/admin/realms/" + props.getRealm() + "/users";

            Map<String, Object> credentials = Map.of(
                    "type", "password",
                    "value", tempPassword,
                    "temporary", true
            );

            // "employeeId" is a plain Keycloak user attribute here; the
            // "employeeId" protocol mapper on the serviceeverz-frontend
            // client (see infra/keycloak/realm-export.json) is what copies
            // it onto the access token so downstream services can recover
            // our numeric DB id instead of only having Keycloak's own UUID
            // (see AuthHeaderRelayFilter / keycloakUser.js).
            Map<String, Object> body = new java.util.HashMap<>();
            body.put("username", user.getEmail());
            body.put("email", user.getEmail());
            body.put("firstName", user.getFirstName());
            body.put("lastName", user.getLastName());
            body.put("enabled", true);
            body.put("emailVerified", true);
            body.put("requiredActions", List.of("UPDATE_PASSWORD"));
            body.put("credentials", List.of(credentials));
            if (user.getEmployeeId() != null) {
                body.put("attributes", Map.of("employeeId", List.of(user.getEmployeeId().toString())));
            }

            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(adminToken);
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);

            ResponseEntity<Void> response = restTemplate.postForEntity(url, request, Void.class);

                URI location = response.getHeaders().getLocation();
                log.info("Created Keycloak user for {} -> {}", user.getEmail(), location);

                return new KeycloakSyncResult(user.getEmail(), KeycloakSyncResult.Status.CREATED,
                    "Created" + (location != null ? " (" + location + ")" : ""));

        } catch (RestClientException ex) {
            log.error("Failed to create Keycloak user for {}: {}", user.getEmail(), ex.getMessage());
            return new KeycloakSyncResult(user.getEmail(), KeycloakSyncResult.Status.FAILED, ex.getMessage());
        }
    }

    /**
     * Creates the user in Keycloak and returns the new Keycloak internal id
     * (UUID) when successful, or null on failure.
     */
    public String createUserReturningId(User user, String tempPassword) {
        KeycloakSyncResult res = createUser(user, tempPassword);
        if (res.getStatus() == KeycloakSyncResult.Status.CREATED || res.getStatus() == KeycloakSyncResult.Status.ALREADY_EXISTS) {
            // Fetch the id by email as a reliable fallback.
            return getUserIdByEmail(user.getEmail());
        }
        return null;
    }

    // ── Update ────────────────────────────────────────────────────────────

    /**
     * Pushes name/email changes made in our UI onto the matching Keycloak
     * user. Username stays as the original email on purpose - Keycloak
     * usernames aren't easily changeable post-creation and our email is
     * already the login identifier, so we only update email/firstName/
     * lastName here. Safe no-op if the user isn't in Keycloak (logs + returns).
     */
    public void updateUser(String previousEmail, String newEmail, String firstName, String lastName) {
        try {
            String userId = getUserIdByEmail(previousEmail);
            if (userId == null) {
                log.warn("Cannot update Keycloak user - {} not found in Keycloak", previousEmail);
                return;
            }

            String adminToken = fetchAdminAccessToken();
            String url = props.getServerUrl() + "/admin/realms/" + props.getRealm() + "/users/" + userId;

            Map<String, Object> body = new java.util.HashMap<>();
            if (newEmail != null && !newEmail.isBlank()) {
                body.put("email", newEmail);
                body.put("username", newEmail);
            }
            if (firstName != null && !firstName.isBlank()) body.put("firstName", firstName);
            if (lastName != null && !lastName.isBlank()) body.put("lastName", lastName);

            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(adminToken);
            headers.setContentType(MediaType.APPLICATION_JSON);

            restTemplate.exchange(url, HttpMethod.PUT, new HttpEntity<>(body, headers), Void.class);
            log.info("Updated Keycloak user {} -> {}", previousEmail, newEmail != null ? newEmail : previousEmail);

        } catch (RestClientException ex) {
            log.error("Failed to update Keycloak user for {}: {}", previousEmail, ex.getMessage());
        }
    }

    // ── Enable / disable (maps to our ACTIVE / DISABLED status) ────────────

    /**
     * Enables or disables the Keycloak account so a DISABLED user in our DB
     * is also blocked from authenticating at the Keycloak layer, not just
     * hidden in our UI. Safe no-op if the user isn't in Keycloak.
     */
    public void setUserEnabled(String email, boolean enabled) {
        try {
            String userId = getUserIdByEmail(email);
            if (userId == null) {
                log.warn("Cannot {} Keycloak user - {} not found in Keycloak",
                        enabled ? "enable" : "disable", email);
                return;
            }

            String adminToken = fetchAdminAccessToken();
            String url = props.getServerUrl() + "/admin/realms/" + props.getRealm() + "/users/" + userId;

            Map<String, Object> body = Map.of("enabled", enabled);

            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(adminToken);
            headers.setContentType(MediaType.APPLICATION_JSON);

            restTemplate.exchange(url, HttpMethod.PUT, new HttpEntity<>(body, headers), Void.class);
            log.info("{} Keycloak user {}", enabled ? "Enabled" : "Disabled", email);

        } catch (RestClientException ex) {
            log.error("Failed to {} Keycloak user {}: {}", enabled ? "enable" : "disable", email, ex.getMessage());
        }
    }

    // ── Delete ────────────────────────────────────────────────────────────

    /** Deletes the Keycloak user matching this email. Safe no-op if not found. */
    public void deleteUser(String email) {
        try {
            String userId = getUserIdByEmail(email);
            if (userId == null) {
                log.warn("Cannot delete Keycloak user - {} not found in Keycloak", email);
                return;
            }

            String adminToken = fetchAdminAccessToken();
            String url = props.getServerUrl() + "/admin/realms/" + props.getRealm() + "/users/" + userId;

            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(adminToken);

            restTemplate.exchange(url, HttpMethod.DELETE, new HttpEntity<>(headers), Void.class);
            log.info("Deleted Keycloak user {}", email);

        } catch (RestClientException ex) {
            log.error("Failed to delete Keycloak user {}: {}", email, ex.getMessage());
        }
    }

    // ── Password policy / brute-force sync (admin-configured policy → realm) ─

    /**
     * Pushes our admin-configured PasswordPolicy (minLength, complexity rules,
     * history count) and lockout settings (maxFailedAttempts,
     * lockoutDurationMinutes) onto the Keycloak realm, so Keycloak enforces
     * exactly what the admin set in our UI instead of a second, separate
     * config living only in Keycloak.
     *
     * passwordPolicy is a single "and"-joined string Keycloak parses, e.g.:
     *   length(8) and digits(1) and lowerCase(1) and upperCase(1)
     *   and specialChars(1) and notUsername and passwordHistory(5)
     */
    public void updateRealmSecuritySettings(int minLength, boolean requireUpper, boolean requireLower,
                                             boolean requireDigit, boolean requireSpecial,
                                             int passwordHistoryCount, int maxFailedAttempts,
                                             int lockoutDurationMinutes) {
        try {
            StringBuilder policy = new StringBuilder();
            policy.append("length(").append(minLength).append(")");
            if (requireDigit) policy.append(" and digits(1)");
            if (requireLower) policy.append(" and lowerCase(1)");
            if (requireUpper) policy.append(" and upperCase(1)");
            if (requireSpecial) policy.append(" and specialChars(1)");
            policy.append(" and notUsername");
            if (passwordHistoryCount > 0) {
                policy.append(" and passwordHistory(").append(passwordHistoryCount).append(")");
            }

            int waitIncrementSeconds = Math.max(60, lockoutDurationMinutes * 60);

            String adminToken = fetchAdminAccessToken();
            String url = props.getServerUrl() + "/admin/realms/" + props.getRealm();

            Map<String, Object> body = new java.util.HashMap<>();
            body.put("passwordPolicy", policy.toString());
            body.put("bruteForceProtected", true);
            body.put("failureFactor", maxFailedAttempts);
            body.put("waitIncrementSeconds", waitIncrementSeconds);
            body.put("maxFailureWaitSeconds", waitIncrementSeconds);

            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(adminToken);
            headers.setContentType(MediaType.APPLICATION_JSON);

            restTemplate.exchange(url, HttpMethod.PUT, new HttpEntity<>(body, headers), Void.class);
            log.info("Synced password policy to Keycloak realm: {}", policy);

        } catch (RestClientException ex) {
            log.error("Failed to sync password policy to Keycloak realm: {}", ex.getMessage());
        }
    }
}
 