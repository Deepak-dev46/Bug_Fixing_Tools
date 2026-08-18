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

  // FIX: ADMIN was working because it's assigned as a REALM role, so it
  // showed up in claims.realm_access.roles. Every other role
  // (RMO, END_USER, SUPPORT_PERSONNEL, ITSM_MANAGER, RESOURCE_OWNER,
  // APPROVAL_MANAGER_L1/L2 ...) is assigned in Keycloak as a CLIENT role on
  // the "serviceeverz-frontend" client, which Keycloak puts in a DIFFERENT
  // claim: claims.resource_access['serviceeverz-frontend'].roles - NOT in
  // realm_access.roles. Reading only realm_access.roles meant roles = []
  // for every non-admin user, so hasRole()/hasEffectiveRole() were always
  // false and ProtectedRoute sent everyone to /unauthorized ("Access
  // Denied"), no matter how correctly the role was assigned on the backend.
  // Merge both claim sources so client-role assignments are picked up too.
  const clientId =
    keycloak?.clientId ||
    import.meta.env.VITE_KEYCLOAK_CLIENT_ID ||
    'serviceeverz-frontend';

  const realmRoles = claims.realm_access?.roles || [];
  const clientRoles = claims.resource_access?.[clientId]?.roles || [];

  // Get roles from Keycloak (realm-level + client-level, deduplicated)
  const roles = [...new Set([...realmRoles, ...clientRoles])].filter(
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
 
  // ADMIN
  if (roles.includes('ADMIN')) {
    return '/dashboard';
  }
 
  // RMO
  if (roles.includes('RMO')) {
    return '/rmo/dashboard';
  }
 
  // ITSM MANAGER
  if (
    roles.includes('ITSM_MANAGER') ||
    effectiveRoles.includes('ITSM_MANAGER')
  ) {
    return '/itsm/overview';
  }
 
  // SUPPORT PERSONNEL
  if (
    roles.includes('SUPPORT_PERSONNEL') ||
    effectiveRoles.includes('SUPPORT_PERSONNEL')
  ) {
    return '/support/dashboard';
  }
 
  // APPROVAL MANAGER L1 / L2
  if (
    effectiveRoles.includes('APPROVAL_MANAGER_L1') ||
    effectiveRoles.includes('APPROVAL_MANAGER_L2')
  ) {
    return '/approvals/queue';
  }
 
  // RESOURCE OWNER
  if (effectiveRoles.includes('RESOURCE_OWNER')) {
    return '/resource-owner/dashboard';
  }
 
  // END USER
  if (roles.includes('END_USER')) {
    return '/user/dashboard';
  }
 
  // Fallback
  return '/user/dashboard';
}
 