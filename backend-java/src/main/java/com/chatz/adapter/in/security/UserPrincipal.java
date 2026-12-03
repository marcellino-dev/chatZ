package com.chatz.adapter.in.security;

import com.chatz.domain.auth.Role;

public record UserPrincipal(String id, Role role, String sectorId) {
}
