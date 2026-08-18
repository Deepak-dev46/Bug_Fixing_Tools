package com.serviceeverz.userservice.passwordpolicy.service;

import com.serviceeverz.userservice.keycloak.service.KeycloakAdminService;
import com.serviceeverz.userservice.passwordpolicy.dto.*;
import com.serviceeverz.userservice.passwordpolicy.entity.PasswordPolicy;
import com.serviceeverz.userservice.passwordpolicy.repository.PasswordPolicyRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class PasswordPolicyServiceImpl implements IPasswordPolicyService {

	private static final Logger log = LoggerFactory.getLogger(PasswordPolicyServiceImpl.class);

	private final PasswordPolicyRepository repo;
	private final KeycloakAdminService keycloakAdminService;

	public PasswordPolicyServiceImpl(PasswordPolicyRepository repo, KeycloakAdminService keycloakAdminService) {
		this.repo = repo;
		this.keycloakAdminService = keycloakAdminService;
	}

	public PasswordPolicyResponse savePolicy(PasswordPolicyRequest req) {
		PasswordPolicy p = repo.findAll().stream().findFirst().orElse(new PasswordPolicy());
		p.setMinLength(req.getMinLength());
		p.setRequireUppercase(req.isRequireUppercase());
		p.setRequireLowercase(req.isRequireLowercase());
		p.setRequireDigit(req.isRequireDigit());
		p.setRequireSpecialChar(req.isRequireSpecialChar());
		p.setPasswordExpiryDays(req.getPasswordExpiryDays());
		p.setPasswordHistoryCount(req.getPasswordHistoryCount());
		p.setMaxFailedAttempts(req.getMaxFailedAttempts());
		p.setLockoutDurationMinutes(req.getLockoutDurationMinutes());
		PasswordPolicy saved = repo.save(p);

		// ── Keycloak sync ────────────────────────────────
		// Whatever the admin sets here becomes the realm's actual enforced
		// policy - not just validation on our side. Soft-fail: the policy
		// still saves in our DB even if Keycloak is unreachable right now.
		try {
			keycloakAdminService.updateRealmSecuritySettings(
					saved.getMinLength(),
					saved.isRequireUppercase(),
					saved.isRequireLowercase(),
					saved.isRequireDigit(),
					saved.isRequireSpecialChar(),
					saved.getPasswordHistoryCount(),
					saved.getMaxFailedAttempts(),
					saved.getLockoutDurationMinutes()
			);
		} catch (Exception ex) {
			log.error("Failed to sync password policy to Keycloak: {}", ex.getMessage());
		}

		return PasswordPolicyResponse.from(saved);
	}

	public PasswordPolicyResponse getPolicy() {
		return repo.findAll().stream().findFirst().map(PasswordPolicyResponse::from)
				.orElseGet(() -> PasswordPolicyResponse.from(repo.save(new PasswordPolicy())));
	}

	@Override
	public PasswordPolicy getActivePolicy() {
		// TODO Auto-generated method stub
		return repo.findAll().stream().findFirst().orElseGet(() -> repo.save(new PasswordPolicy()));
	}
	
}
 