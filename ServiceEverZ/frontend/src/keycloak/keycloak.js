// src/keycloak/keycloak.js
//
// One shared Keycloak instance for the whole app. Matches the
// "serviceeverz-frontend" public client in infra/keycloak/realm-export.json
// (standardFlowEnabled: true, directAccessGrantsEnabled: false, PKCE S256).
//
// KEYCLOAK_URL must be the browser-reachable address (the docker-compose
// mapping is "8180:8080" -> http://localhost:8180 from the host machine).
import Keycloak from 'keycloak-js';
 
const KEYCLOAK_URL   = import.meta.env.VITE_KEYCLOAK_URL   || 'http://localhost:8180';
const KEYCLOAK_REALM = import.meta.env.VITE_KEYCLOAK_REALM || 'serviceeverz';
const KEYCLOAK_CLIENT_ID = import.meta.env.VITE_KEYCLOAK_CLIENT_ID || 'serviceeverz-frontend';
 
const keycloak = new Keycloak({
  url: KEYCLOAK_URL,
  realm: KEYCLOAK_REALM,
  clientId: KEYCLOAK_CLIENT_ID,
});
 
// keycloak-js only allows init() to be called once per instance - a second
// call either throws ("A 'Keycloak' instance can only be initialized once")
// or silently no-ops depending on version, and in both cases it never
// re-attempts the code exchange. React 18 StrictMode intentionally runs
// effects twice on initial mount in dev, so AuthContext's own useEffect can
// end up calling init() twice for the SAME page load - the first call (the
// one that actually processes ?code=&state=) can lose the race to the
// second, which then resolves authenticated:false with no network request
// at all (nothing to see in the Network tab), and the app just looks like
// it "went back to the sign-in page" right after a successful Keycloak
// login/OTP. Caching the promise here - outside React entirely - means
// init() is physically only ever invoked once per page load, no matter how
// many times a component effect calls initKeycloak().
let initPromise = null;
export function initKeycloak(options) {
  if (!initPromise) {
    initPromise = keycloak.init(options);
  }
  return initPromise;
}

// ---------------------------------------------------------------------------
// Change password
// ---------------------------------------------------------------------------
//
// Redirects the already-logged-in user straight into Keycloak's
// UPDATE_PASSWORD required-action form (kc_action=UPDATE_PASSWORD) instead
// of our own custom "change password" API/form. Keycloak validates the new
// password against the realm's live passwordPolicy (length, complexity,
// passwordHistory(N) reuse-block - see infra/keycloak/realm-export.json /
// KeycloakAdminService.updateRealmSecuritySettings()) and stores the
// credential itself, so our DB never needs to know the new password.
//
// On success Keycloak redirects back to redirectUri with a fresh token.
export function changePassword(redirectUri = window.location.origin + '/') {
  return keycloak.login({
    action: 'UPDATE_PASSWORD',
    redirectUri,
  });
}

export default keycloak;
 
 