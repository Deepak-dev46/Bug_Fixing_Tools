// FILE: src/context/AuthContext.jsx

import React, {
  createContext,
  useContext,
  useState,
  useEffect,
  useCallback,
  useRef,
} from 'react';

import { useNavigate } from 'react-router-dom';
import { tokenUtils } from '../utils/tokenUtils';
import keycloak, { initKeycloak } from '../keycloak/keycloak';

import {
  buildUserFromKeycloakToken,
  redirectPathForUser,
} from '../keycloak/keycloakUser';

const AuthContext = createContext(null);

export const PWD_EXPIRY_NOTIFIED_KEY_PREFIX =
  'sez_pwd_expiry_shown_';

export const AuthProvider = ({ children }) => {
  const [user, setUser] = useState(null);
  const [loading, setLoading] = useState(true);
  const [authError, setAuthError] = useState(null);

  const navigate = useNavigate();

  const initStarted = useRef(false);

  // ---------------------------------------------------------
  // Apply Keycloak session
  // ---------------------------------------------------------

  const applyKeycloakSession = useCallback(async (kc) => {
    const userData = buildUserFromKeycloakToken(kc);

    // -------------------------------------------------------
    // Store Keycloak token FIRST.
    //
    // userAxios's request interceptor reads the bearer token from
    // localStorage (tokenUtils.getToken()) on every call - it does not
    // know about `kc` directly. The role-features lookup below fires
    // userAxios requests, so if we saved the token AFTER that lookup,
    // those very first requests went out with no Authorization header
    // at all, api-gateway's oauth2ResourceServer rejected them with
    // 401 (WWW-Authenticate: Bearer), and the app read that as "not
    // authorized" and bounced the user to /unauthorized right after a
    // successful Keycloak login. Saving the token before any API call
    // that depends on it fixes the race.
    // -------------------------------------------------------

    const expiresIn = kc.tokenParsed?.exp
      ? Math.max(
        0,
        kc.tokenParsed.exp -
        Math.floor(Date.now() / 1000)
      )
      : undefined;

    tokenUtils.setToken(
      kc.token,
      expiresIn
    );

    let allowedFeatures = null;

    // ADMIN can access everything
    if (!userData.roles.includes('ADMIN')) {
      try {
        const { roleFeatureApi } = await import(
          '../api/roleFeatureApi'
        );

        const featureSets = await Promise.allSettled(
          userData.roles.map((role) =>
            roleFeatureApi
              .getEnabledKeys(role)
              .then((res) => res.data || [])
          )
        );

        const merged = new Set();

        featureSets.forEach((result) => {
          if (result.status === 'fulfilled') {
            result.value.forEach((feature) => {
              merged.add(feature);
            });
          }
        });

        allowedFeatures = [...merged];
      } catch (error) {
        console.error(
          'Failed to load role features:',
          error
        );

        // null means no feature restrict ion
        allowedFeatures = null;
      }
    }

    const normalisedUser = {
      ...userData,

      allowedFeatures,

      // Keycloak is responsible for authentication.
      // Keep these for compatibility with existing UI.
      passwordExpiringSoon: false,
      daysUntilPasswordExpiry: null,
    };


    setUser(normalisedUser);

    tokenUtils.setUser(normalisedUser);

    return normalisedUser;
  }, [user]);

  // ---------------------------------------------------------
  // Initialize Keycloak
  // ---------------------------------------------------------

  useEffect(() => {
    if (initStarted.current) {
      return;
    }

    initStarted.current = true;

    const params = new URLSearchParams(
      window.location.search
    );

    const returningFromKeycloak =
      params.has('code') &&
      params.has('state');

    const kcError = params.get('error');

    const kcErrorDescription =
      params.get('error_description');

    // -------------------------------------------------------
    // Keycloak returned an error
    // -------------------------------------------------------

    if (kcError) {
      console.error(
        'Keycloak login error:',
        kcError,
        kcErrorDescription
      );

      setAuthError(
        kcErrorDescription
          ? decodeURIComponent(
            kcErrorDescription.replace(/\+/g, ' ')
          )
          : `Login failed (${kcError}). Please try again.`
      );
    }

    // -------------------------------------------------------
    // Initialize Keycloak
    // -------------------------------------------------------

    initKeycloak({
      pkceMethod: 'S256',
      checkLoginIframe: false,
    })
      .then(async (authenticated) => {
        if (authenticated) {
          setAuthError(null);

          const normalisedUser =
            await applyKeycloakSession(keycloak);

          // Remove OAuth parameters from browser URL when present
          if (returningFromKeycloak) {
            window.history.replaceState(
              {},
              document.title,
              window.location.pathname
            );
          }

          // Always navigate to the role-specific landing page after login.
          // Previously this only ran when Keycloak returned `code`/`state`.
          // That caused some successful logins to stay on the root admin
          // layout (→ /dashboard) instead of being routed by role.
          navigate(
            redirectPathForUser(normalisedUser),
            {
              replace: true,
            }
          );
        } else {
          tokenUtils.clearAll();

          if (
            returningFromKeycloak &&
            !kcError
          ) {
            setAuthError(
              'Your login session expired before it could complete. Please sign in again.'
            );
          }
        }
      })
      .catch((error) => {
        console.error(
          'Keycloak initialization failed:',
          error
        );

        tokenUtils.clearAll();


        console.log("Raji Oru Mutaall, Aana Raaji Confirm Muttal Thaan.. BY Mental RAJI4.");
        setUser(null);


        setAuthError(
          error?.error_description ||
          error?.message ||
          'Something went wrong while signing you in. Please try again.'
        );
      })
      .finally(() => {
        setLoading(false);
      });

    // -------------------------------------------------------
    // Token refresh
    // -------------------------------------------------------

    keycloak.onTokenExpired = () => {
      keycloak
        .updateToken(30)
        .then(() => {
          if (keycloak.token) {
            const expiresIn =
              keycloak.tokenParsed?.exp
                ? Math.max(
                  0,
                  keycloak.tokenParsed.exp -
                  Math.floor(
                    Date.now() / 1000
                  )
                )
                : undefined;

            tokenUtils.setToken(
              keycloak.token,
              expiresIn
            );
          }
        })
        .catch((error) => {
          console.error(
            'Keycloak token refresh failed:',
            error
          );

          tokenUtils.clearAll();
          setUser(null);


          console.log("Raji Oru Mutaall, Aana Raaji Confirm Muttal Thaan.. BY Mental RAJI.5.");

          setAuthError(
            'Your session has expired. Please sign in again.'
          );
        });
    };

    return () => {
      keycloak.onTokenExpired = undefined;
    };

  }, [
    applyKeycloakSession,
    navigate,
  ]);

  // ---------------------------------------------------------
  // Login
  // ---------------------------------------------------------

  // const loginWithKeycloak = useCallback(() => {
  //   setAuthError(null);

  //   keycloak.login({
  //     redirectUri:
  //       window.location.origin + '/',
  //   });
  // }, []);
  // // // AFTER
  // const loginWithKeycloak = useCallback(() => {


  //   setAuthError(null);

  //   keycloak.login({
  //     redirectUri: window.location.origin + '/'
  //   });

  // }, []);


  //start 
  // const handleRoleNavigation = (response, navigate, setAuthError) => { };
  const loginWithKeycloak = useCallback(() => {
    setAuthError(null);

    keycloak.login({
      redirectUri: window.location.origin + '/',
    });
  }, [keycloak]);

  

  // /end

  // ---------------------------------------------------------
  // Logout
  // ---------------------------------------------------------

  const logout = useCallback(async () => {
    try {
      tokenUtils.clearAll();
      setUser(null);


      await keycloak.logout({
        redirectUri:
          window.location.origin + '/login',
      });
    } catch (error) {
      console.error(
        'Keycloak logout failed:',
        error
      );

      // Even if Keycloak logout fails,
      // clear local application session.
      tokenUtils.clearAll();
      setUser(null);

      console.log("Raji Oru Mutaall, Aana Raaji Confirm Muttal Thaan.. BY Mental RAJI.. 1");

      navigate('/login', {
        replace: true,
      });
    }
  }, [navigate]);

  // ---------------------------------------------------------
  // Role helpers
  // ---------------------------------------------------------

  const hasRole = useCallback(
    (role) =>
      Boolean(
        user?.roles?.includes(role)
      ),
    [user]
  );




  const hasEffectiveRole = useCallback(
    (role) =>
      Boolean(
        user?.effectiveRoles?.includes(role)
      ),
    [user]
  );

  // ---------------------------------------------------------
  // Feature access
  // ---------------------------------------------------------

  const canAccess = useCallback(
    (featureKey) => {
      // ADMIN gets everything
      if (
        user?.roles?.includes('ADMIN')
      ) {
        return true;
      }

      // No restriction configured
      if (
        user?.allowedFeatures === null ||
        user?.allowedFeatures === undefined
      ) {
        return true;
      }

      return Boolean(
        user.allowedFeatures.includes(
          featureKey
        )
      );
    },
    [user]
  );

  // ---------------------------------------------------------
  // Convenience role functions
  // ---------------------------------------------------------

  const isAdmin = useCallback(
    () => hasRole('ADMIN'),
    [hasRole]
  );

  const isRMO = useCallback(
    () => hasRole('RMO'),
    [hasRole]
  );

  const isEndUser = useCallback(
    () => hasRole('END_USER'),
    [hasRole]
  );



  const isITSMManager = useCallback(
    () =>
      hasEffectiveRole(
        'ITSM_MANAGER'
      ),
    [hasEffectiveRole]
  );

  const isSupportPersonnel = useCallback(
    () =>
      hasEffectiveRole(
        'SUPPORT_PERSONNEL'
      ),
    [hasEffectiveRole]
  );

  const isApprovalManagerL1 =
    useCallback(
      () =>
        hasEffectiveRole(
          'APPROVAL_MANAGER_L1'
        ),
      [hasEffectiveRole]
    );

  const isApprovalManagerL2 =
    useCallback(
      () =>
        hasEffectiveRole(
          'APPROVAL_MANAGER_L2'
        ),
      [hasEffectiveRole]
    );

  const isResourceOwner =
    useCallback(
      () =>
        hasEffectiveRole(
          'RESOURCE_OWNER'
        ),
      [hasEffectiveRole]
    );

  // ---------------------------------------------------------
  // Authentication state
  // ---------------------------------------------------------

  const isAuthenticated =
    Boolean(
      user &&
      keycloak.authenticated &&
      tokenUtils.isTokenValid()
    );

  // ---------------------------------------------------------
  // Password expiry compatibility
  // ---------------------------------------------------------

  const clearPasswordExpiryWarning =
    useCallback(() => {
      setUser((previousUser) => {
        if (!previousUser) {
          return previousUser;
        }

        const updatedUser = {
          ...previousUser,
          passwordExpiringSoon: false,
          daysUntilPasswordExpiry: null,
        };

        tokenUtils.setUser(
          updatedUser
        );

        console.log("Raji Oru Mutaall, Aana Raaji Confirm Muttal Thaan.. BY Mental RAJI.. 2");
        return updatedUser;
      });

    }, []);



  // ---------------------------------------------------------
  // Context
  // ---------------------------------------------------------

  return (
    <AuthContext.Provider
      value={{
        user,

        loading,

        authError,

        clearAuthError: () =>
          setAuthError(null),

        loginWithKeycloak,

        logout,

        isAuthenticated,

        hasRole,

        hasEffectiveRole,

        canAccess,

        isAdmin,

        isRMO,

        isEndUser,

        isITSMManager,

        isSupportPersonnel,

        isApprovalManagerL1,

        isApprovalManagerL2,

        isResourceOwner,

        clearPasswordExpiryWarning,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
};

// -----------------------------------------------------------
// useAuth hook
// -----------------------------------------------------------

export const useAuth = () => {
  const context = useContext(
    AuthContext
  );

  if (!context) {
    throw new Error(
      'useAuth must be used inside AuthProvider'
    );
  }

  return context;
};

