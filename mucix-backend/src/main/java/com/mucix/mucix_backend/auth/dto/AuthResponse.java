package com.mucix.mucix_backend.auth.dto;

import java.time.Instant;

public class AuthResponse {
    private String accessToken;
    private String tokenType = "Bearer";
    private Instant expiresAt;
    private AuthUserResponse user;

    public AuthResponse() {
    }

    public AuthResponse(String accessToken, Instant expiresAt, AuthUserResponse user) {
        this.accessToken = accessToken;
        this.expiresAt = expiresAt;
        this.user = user;
    }

    public String getAccessToken() {
        return accessToken;
    }

    public void setAccessToken(String accessToken) {
        this.accessToken = accessToken;
    }

    public String getTokenType() {
        return tokenType;
    }

    public void setTokenType(String tokenType) {
        this.tokenType = tokenType;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public AuthUserResponse getUser() {
        return user;
    }

    public void setUser(AuthUserResponse user) {
        this.user = user;
    }
}
