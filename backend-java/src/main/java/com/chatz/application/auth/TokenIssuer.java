package com.chatz.application.auth;

import com.chatz.domain.auth.Role;

public interface TokenIssuer {
    String issue(String subject, Role role);
}
