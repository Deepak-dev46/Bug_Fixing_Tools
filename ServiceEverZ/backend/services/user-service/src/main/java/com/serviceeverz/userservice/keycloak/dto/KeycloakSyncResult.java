package com.serviceeverz.userservice.keycloak.dto;

public class KeycloakSyncResult {

    public enum Status { CREATED, ALREADY_EXISTS, FAILED }

    private final String email;
    private final Status status;
    private final String message;

    public KeycloakSyncResult(String email, Status status, String message) {
        this.email = email;
        this.status = status;
        this.message = message;
    }

    public String getEmail() { return email; }
    public Status getStatus() { return status; }
    public String getMessage() { return message; }
}
