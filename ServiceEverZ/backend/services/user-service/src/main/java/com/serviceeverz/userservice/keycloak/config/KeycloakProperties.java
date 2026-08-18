package com.serviceeverz.userservice.keycloak.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "keycloak")
public class KeycloakProperties {

    /** e.g. http://keycloak:8080 (internal docker network URL, no trailing slash) */
    private String serverUrl;

    /** Realm name, e.g. serviceeverz */
    private String realm;

    /** Confidential client with serviceAccountsEnabled + manage-users role */
    private String adminClientId;

    private String adminClientSecret;

    public String getServerUrl() { return serverUrl; }
    public void setServerUrl(String serverUrl) { this.serverUrl = serverUrl; }

    public String getRealm() { return realm; }
    public void setRealm(String realm) { this.realm = realm; }

    public String getAdminClientId() { return adminClientId; }
    public void setAdminClientId(String adminClientId) { this.adminClientId = adminClientId; }

    public String getAdminClientSecret() { return adminClientSecret; }
    public void setAdminClientSecret(String adminClientSecret) { this.adminClientSecret = adminClientSecret; }
}
