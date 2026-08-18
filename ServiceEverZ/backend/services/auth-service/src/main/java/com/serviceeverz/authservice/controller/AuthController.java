package com.serviceeverz.authservice.controller;


import java.util.List;
import com.serviceeverz.authservice.dto.*;
import com.serviceeverz.authservice.entity.SupportLogin;
import com.serviceeverz.authservice.service.AuthServiceImpl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

// NOTE: /login, /verify-otp, /resend-otp removed — Keycloak now issues tokens
// directly to the frontend via the Authorization Code + PKCE flow.
// The api-gateway validates Keycloak-issued JWTs itself.
//
// NOTE: /forgot-password, /verify-reset-otp, /reset-password also removed —
// Keycloak's own hosted login page now has a built-in "Forgot password?"
// link (realm "resetPasswordAllowed": true) backed by Keycloak's built-in
// SMTP email, so this custom OTP-over-email reset flow (and
// IForgotPasswordService/ForgotPasswordServiceImpl behind it) is no longer
// wired up here. Those classes are left in place only in case anything else
// still references them directly; nothing reaches them through this
// controller anymore.
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthServiceImpl authService;

    public AuthController(AuthServiceImpl authService) {
        this.authService = authService;
    }
    
    @PostMapping("/logoutStatus")
    public ResponseEntity<String> logoutStatus(@RequestBody UserDetailDto dto){
    	return ResponseEntity.ok(authService.logoutStatus(dto));
    }

     
    @GetMapping("/loginData")
    public ResponseEntity<List<SupportLogin>> getLoginData() {
        return ResponseEntity.ok(authService.getLoginData());
    }   
     
}
 