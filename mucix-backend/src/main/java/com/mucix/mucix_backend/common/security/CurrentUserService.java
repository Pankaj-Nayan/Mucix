package com.mucix.mucix_backend.common.security;

import com.mucix.mucix_backend.common.exception.InvalidCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Resolves the authenticated user from the validated JWT in the security context.
 */
@Component
public class CurrentUserService {

    public Long getUserId() {
        return Long.valueOf(getJwt().getSubject());
    }

    public Jwt getJwt() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof Jwt jwt)) {
            throw new InvalidCredentialsException("Authentication required");
        }
        return jwt;
    }
}
