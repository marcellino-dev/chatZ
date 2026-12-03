package com.chatz.domain.auth;

import java.time.Instant;
import java.util.List;

public interface AdminUserRepository {
    User createAgent(String name, String email, String passwordHash, String sectorId, Instant statusChangedAt);

    List<User> findAgents();

    User update(String id, Changes changes, Instant updatedAt);

    User deactivate(String id, Instant updatedAt);

    record Changes(
            boolean nameProvided, String name,
            boolean emailProvided, String email,
            boolean passwordProvided, String passwordHash,
            boolean roleProvided, Role role,
            boolean sectorProvided, String sectorId,
            boolean activeProvided, Boolean active
    ) {
    }
}
