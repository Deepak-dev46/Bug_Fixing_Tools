package com.serviceeverz.roleservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;

// @FeignClient(name = "user-service")
// public interface UserClient {
//     @GetMapping("/api/v1/internal/users/{userId}/active")
//     boolean isUserActive(@PathVariable("userId") Long userId);
// }

// @FeignClient(name = "user-service")
// public interface UserClient {
//     @GetMapping("/api/v1/internal/users/{userId}/active")
//     boolean isUserActive(@PathVariable("userId") Long userId);
// }
 

@FeignClient(name = "user-service")
public interface UserClient {
    @GetMapping("/api/v1/internal/users/{userId}/active")
    boolean isUserActive(@PathVariable("userId") String userId);
 
    // Fetch full user details to get firstName + lastName
    @GetMapping("/api/v1/admin/users/{userId}")
    java.util.Map<String, Object> getUserById(@PathVariable("userId") String userId);

    // Re-pushes this user's current roles onto their Keycloak account.
    // Call after any role mapping change (assign/revoke) — otherwise the
    // user's Keycloak token never reflects the role and they get Access
    // Denied even after a successful login/password reset.
    @PostMapping("/api/v1/internal/keycloak/sync-roles/{userId}")
    java.util.Map<String, Object> syncKeycloakRoles(@PathVariable("userId") String userId);
}
 

 