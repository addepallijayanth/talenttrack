package com.talenttrack.config;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Tells a client who is logged in and what they may do, so the UI can hide actions the user cannot perform. */
@RestController
@Tag(name = "Session")
@SecurityRequirement(name = "basicAuth")
class CurrentUserController {

    record CurrentUser(String username, List<String> roles) {
    }

    @GetMapping("/api/v1/me")
    @Operation(summary = "Current user and roles")
    CurrentUser me(Authentication authentication) {
        List<String> roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                // Spring Security also adds non-role authorities (e.g. FACTOR_PASSWORD); only roles matter here.
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring("ROLE_".length()))
                .sorted()
                .toList();
        return new CurrentUser(authentication.getName(), roles);
    }
}
