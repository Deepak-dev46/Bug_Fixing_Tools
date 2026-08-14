// src/keycloak/keycloakUser.js
 
// Converts the Keycloak token into the user object expected
// by the existing ServiceEverZ application.
 
const KEYCLOAK_BUILTIN_ROLES = new Set([
  'offline_access',
  'uma_authorization',
  'default-roles-serviceeverz',
]);
 
/**
 * Build application user from Keycloak token.
 */
export function buildUserFromKeycloakToken(keycloak) {
  const claims = keycloak?.tokenParsed || {};
 
  // Get realm roles from Keycloak
  const roles = (claims.realm_access?.roles || []).filter(
    (role) => !KEYCLOAK_BUILTIN_ROLES.has(role)
  );
 
  const fullName =
    claims.name ||
    `${claims.given_name || ''} ${claims.family_name || ''}`.trim() ||
    claims.preferred_username ||
    '';
 
  return {
    // Prefer custom employeeId claim if configured in Keycloak.
    // Otherwise use Keycloak subject ID.
    userId: claims.employeeId || claims.sub,
 
    // Keycloak normally provides email claim.
    email:
      claims.email ||
      claims.preferred_username ||
      '',
 
    fullName,
 
    // Application roles
    roles,
 
    // Initially use realm roles as effective roles.
    // This can later be enriched from your backend/DB.
    effectiveRoles: roles,
 
    // Keycloak handles authentication.
    firstLogin: false,
 
    // User is authenticated through Keycloak.
    status: 'ACTIVE',
  };
}
 
/**
 * Decide where the user should be redirected
 * after successful Keycloak authentication.
 */
export function redirectPathForUser(userData) {
  const roles = userData?.roles || [];
  const effectiveRoles = userData?.effectiveRoles || [];
 
  // ---------------------------------------------------------
  // ADMIN
  // ---------------------------------------------------------
 
  if (roles.includes('ADMIN')) {
    return '/dashboard';
  }
 
  // ---------------------------------------------------------
  // RMO
  // ---------------------------------------------------------
 
  if (roles.includes('RMO')) {
    return '/rmo/dashboard';
  }
 
  // ---------------------------------------------------------
  // ITSM MANAGER
  // ---------------------------------------------------------
 
  if (
    roles.includes('ITSM_MANAGER') ||
    effectiveRoles.includes('ITSM_MANAGER')
  ) {
    return '/itsm/dashboard';
  }
 
  // ---------------------------------------------------------
  // SUPPORT PERSONNEL
  // ---------------------------------------------------------
 
  if (
    roles.includes('SUPPORT_PERSONNEL') ||
    effectiveRoles.includes('SUPPORT_PERSONNEL')
  ) {
    return '/support/dashboard';
  }
 
  // ---------------------------------------------------------
  // END USER
  // ---------------------------------------------------------
 
  if (roles.includes('END_USER')) {
 
    if (
      effectiveRoles.includes('APPROVAL_MANAGER_L1')
    ) {
      return '/approvals/queue';
    }
 
    if (
      effectiveRoles.includes('APPROVAL_MANAGER_L2')
    ) {
      return '/approvals/queue';
    }
 
    if (
      effectiveRoles.includes('RESOURCE_OWNER')
    ) {
      return '/resource-owner/dashboard';
    }
 
    if (
      effectiveRoles.includes('ITSM_MANAGER')
    ) {
      return '/itsm/dashboard';
    }
 
    return '/user/dashboard';
  }
 
  // ---------------------------------------------------------
  // DEFAULT
  // ---------------------------------------------------------
 
  return '/user/dashboard';
}
 