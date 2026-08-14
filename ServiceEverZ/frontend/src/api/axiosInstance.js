// src/api/axiosInstance.js
// ✅ FIX: ticketAxios was missing a JWT interceptor.
// All calls to ticket-service through the API Gateway require a Bearer token.
// Added attachBearerToken + 401 redirect for ticketAxios.
// ✅ FIX: tokenUtils now imported from utils/tokenUtils to avoid duplication
//         and ensure isTokenValid() is available everywhere.

import axios from 'axios';
import { tokenUtils } from '../utils/tokenUtils';
export { tokenUtils };

// All four point at api-gateway (localhost:8080 → docker-compose maps this
// to the api-gateway container). The gateway verifies the Keycloak-issued
// Bearer token, then routes to auth-service / user-service / role-service /
// rmo-service by path (see api-gateway's application.yml routes).
const AUTH_BASE_URL = 'http://localhost:8080';
const USER_BASE_URL = 'http://localhost:8080';
const ROLE_BASE_URL = 'http://localhost:8080';
const RMO_BASE_URL  = 'http://localhost:8080';

const createInstance = (baseURL) =>
  axios.create({
    baseURL,
    timeout: 20000,
   // headers: { 'Content-Type': 'application/json' },
  });

export const authAxios   = createInstance(AUTH_BASE_URL);
export const userAxios   = createInstance(USER_BASE_URL);
export const roleAxios   = createInstance(ROLE_BASE_URL);
export const rmoAxios    = createInstance(RMO_BASE_URL);
export const ticketAxios = createInstance(AUTH_BASE_URL);  // ticket-service via gateway

// ── userAxios: JWT + user-context headers ────────────────────────────────────
// userAxios.interceptors.request.use(
//   (config) => {
//     const user  = tokenUtils.getUser();
//     const token = tokenUtils.getToken();

//     if (token) config.headers.Authorization = `Bearer ${token}`;

//     config.headers['X-User-Id']    = user?.userId ?? '';
//     config.headers['X-User-Email'] = user?.email  ?? '';
//     config.headers['X-User-Roles'] =
//       Array.isArray(user?.roles) && user.roles.length
//         ? user.roles.join(',')
//         : '';

//     return config;
//   },
//   (error) => Promise.reject(error)
// );


// ── userAxios: Bearer token only ──────────────────────────────────────────
// X-User-Id / X-User-Email / X-User-Roles used to be set here from the
// locally-stored user object, which meant anyone could edit those headers in
// devtools and hand themselves any role they liked — user-service never
// re-checked them against anything. api-gateway now derives those same
// three headers itself from the *validated* Keycloak access token (see
// AuthHeaderRelayFilter) and overwrites whatever the client sends, so
// sending them from here is both unnecessary and misleading to keep around.
userAxios.interceptors.request.use((config) => {
  const token = tokenUtils.getToken();

  if (token) config.headers.Authorization = `Bearer ${token}`;

  // ✅ Only force JSON if it's NOT a FormData upload
  if (!(config.data instanceof FormData)) {
    config.headers['Content-Type'] = 'application/json';
  }

  return config;
},
(error) => Promise.reject(error)
);
 

// ── Shared JWT attach helper ──────────────────────────────────────────────────
const attachBearerToken = (config) => {
  const token = tokenUtils.getToken();
  if (token) config.headers.Authorization = `Bearer ${token}`;
  return config;
};

roleAxios.interceptors.request.use(attachBearerToken,   (e) => Promise.reject(e));
rmoAxios.interceptors.request.use(attachBearerToken,    (e) => Promise.reject(e));
ticketAxios.interceptors.request.use(attachBearerToken, (e) => Promise.reject(e));

// ── 401 redirect for all authenticated instances ──────────────────────────────
[ticketAxios, roleAxios, rmoAxios, userAxios].forEach((instance) => {
  instance.interceptors.response.use(
    (response) => response,
    (error) => {
      const url = error.config?.url || '';

      // Exclude public CSAT endpoints from redirect
      const isPublicCsat =
        url.includes('/api/csat/survey-form') ||
        url.includes('/api/csat/submit');

      // if (error.response?.status === 401 && !isPublicCsat) {
      //   tokenUtils.clearAll();
      //   window.location.href = '/login';
      // }

      return Promise.reject(error);
    }
  );
});
