// FILE: auth-service/src/main/java/com/serviceeverz/authservice/service/AuthServiceImpl.java
package com.serviceeverz.authservice.service;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.serviceeverz.authservice.dto.UserDetailDto;
import com.serviceeverz.authservice.entity.SupportLogin;
import com.serviceeverz.authservice.repository.SupportLoginRepository;

// NOTE: login(), verifyOtp(), resendOtp() removed — Keycloak now handles
// credential checks, OTP/MFA, brute-force lockout and token issuance.
// userServiceClient / roleServiceClient / rmoServiceClient / jwtUtil /
// passwordEncoder / otpRepository / emailClient / passwordExpiryUtil
// are no longer needed here (they're still used by ForgotPasswordServiceImpl
// for the password-reset flow, which is unchanged).
@Service
public class AuthServiceImpl {

    private final SupportLoginRepository supportLoginRepo;

    @Autowired
    public AuthServiceImpl(SupportLoginRepository supportLoginRepo) {
        this.supportLoginRepo = supportLoginRepo;
    }

    public String logoutStatus(UserDetailDto dto) {
        try {
            SupportLogin records = new SupportLogin();
            records.setEmail(dto.getEmail());
            records.setStatus("LOGOUT");
            records.setTime(LocalDateTime.now());
            supportLoginRepo.save(records);
        } catch (Exception e) {
            e.printStackTrace();
            return e.getMessage();
        }
        return "Audited..";
    }

    public List<SupportLogin> getLoginData() {
        return supportLoginRepo.findAll();
    }
}
