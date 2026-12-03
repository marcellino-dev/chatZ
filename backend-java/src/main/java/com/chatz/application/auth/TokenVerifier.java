package com.chatz.application.auth;

import com.chatz.domain.auth.Role;

public interface TokenVerifier {
    Claims verify(String token);

    record Claims(String subject, Role role) {
    }
}
