package com.mucix.mucix_backend.auth.dto;

import com.mucix.mucix_backend.auth.entity.User;

import java.time.Instant;

public class AuthUserResponse {
    private Long id;
    private String displayName;
    private String email;
    private Instant createdAt;

    public static AuthUserResponse from(User user) {
        AuthUserResponse response = new AuthUserResponse();
        response.setId(user.getId());
        response.setDisplayName(user.getDisplayName());
        response.setEmail(user.getEmail());
        response.setCreatedAt(user.getCreatedAt());
        return response;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
