package com.serviceeverz.authservice.controller;


import java.util.List;
import com.serviceeverz.authservice.dto.*;
import com.serviceeverz.authservice.entity.SupportLogin;
import com.serviceeverz.authservice.service.AuthServiceImpl;
import com.serviceeverz.authservice.service.IForgotPasswordService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

// NOTE: /login, /verify-otp, /resend-otp removed — Keycloak now issues tokens
// directly to the frontend via the Authorization Code + PKCE flow.
// The api-gateway validates Keycloak-issued JWTs itself.
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthServiceImpl authService;
    private final IForgotPasswordService forgotPasswordService;

    public AuthController(AuthServiceImpl authService, IForgotPasswordService forgotPasswordService) {
        this.authService = authService;
        this.forgotPasswordService = forgotPasswordService;
    }
    
    @PostMapping("/logoutStatus")
    public ResponseEntity<String> logoutStatus(@RequestBody UserDetailDto dto){
    	return ResponseEntity.ok(authService.logoutStatus(dto));
    }

     
    @GetMapping("/loginData")
    public ResponseEntity<List<SupportLogin>> getLoginData() {
        return ResponseEntity.ok(authService.getLoginData());
    }   

    @PostMapping("/forgot-password")
    public ResponseEntity<String> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        forgotPasswordService.forgotPassword(request);
        return ResponseEntity.ok("If account exists, reset instructions sent");
    }

    @PostMapping("/verify-reset-otp")
    public ResponseEntity<String> verifyResetOtp(@Valid @RequestBody VerifyResetOtpRequest request) {
        forgotPasswordService.verifyResetOtp(request);
        return ResponseEntity.ok("OTP verified successfully");
    }

    @PostMapping("/reset-password")
    public ResponseEntity<String> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        forgotPasswordService.resetPassword(request);
        return ResponseEntity.ok("Password reset successfully");
    }
     
}
