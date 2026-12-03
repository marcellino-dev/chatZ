package com.chatz.adapter.out.persistence;

import com.chatz.application.auth.AuthException;
import com.chatz.domain.auth.AdminUserRepository;
import com.chatz.domain.auth.AdminUserRepository.Changes;
import com.chatz.domain.auth.AgentStatus;
import com.chatz.domain.auth.Role;
import com.chatz.domain.auth.SectorSummary;
import com.chatz.domain.auth.User;
import com.chatz.domain.auth.UserRepository;
import com.chatz.domain.auth.UserRepository.PreferenceChanges;
import com.chatz.domain.auth.UserRepository.ProfileChanges;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcUserRepository implements UserRepository, AdminUserRepository {
    private static final String USER_SELECT = """
            SELECT u."id", u."name", u."role"::text AS "role", u."active", u."email",
                   u."password", u."phone", u."company", u."profilePictureUrl",
                   u."status"::text AS "status", u."statusChangedAt", u."soundEnabled",
                   u."desktopNotifications", u."notificationSound", u."sectorId",
                   u."createdAt", s."id" AS "joinedSectorId",
                   s."name" AS "sectorName", s."slug" AS "sectorSlug"
            FROM "users" u
            LEFT JOIN "sectors" s ON s."id" = u."sectorId"
            """;

    private final JdbcTemplate jdbc;

    public JdbcUserRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<User> findByEmail(String email) {
        return queryOne(" WHERE lower(u.\"email\") = lower(?)", email);
    }

    @Override
    public Optional<User> findById(String id) {
        return queryOne(" WHERE u.\"id\" = ?", id);
    }

    @Override
    public User activateAgentIfOffline(String id, Instant changedAt) {
        jdbc.update("""
                UPDATE "users"
                SET "status" = CAST(? AS "AgentStatus"), "statusChangedAt" = ?, "updatedAt" = CURRENT_TIMESTAMP
                WHERE "id" = ? AND "status" = CAST(? AS "AgentStatus")
                """, AgentStatus.ONLINE.name(), Timestamp.from(changedAt), id, AgentStatus.OFFLINE.name());
        return findById(id).orElseThrow(() -> new AuthException("Usuário não encontrado", 404));
    }

    @Override
    public User updateProfile(String id, ProfileChanges changes) {
        List<String> assignments = new ArrayList<>();
        List<Object> values = new ArrayList<>();
        if (changes.nameProvided()) {
            assignments.add("\"name\" = ?");
            values.add(changes.name());
        }
        if (changes.emailProvided()) {
            assignments.add("\"email\" = ?");
            values.add(changes.email());
        }
        if (changes.phoneProvided()) {
            assignments.add("\"phone\" = ?");
            values.add(changes.phone());
        }
        assignments.add("\"updatedAt\" = CURRENT_TIMESTAMP");
        values.add(id);

        try {
            int changed = jdbc.update("UPDATE \"users\" SET " + String.join(", ", assignments) + " WHERE \"id\" = ?", values.toArray());
            if (changed == 0) {
                throw new AuthException("Usuário não encontrado", 404);
            }
        } catch (DuplicateKeyException exception) {
            String message = exception.getMostSpecificCause().getMessage();
            if (message != null && message.contains("email")) {
                throw new AuthException("Este email já está cadastrado", 409);
            }
            if (message != null && message.contains("phone")) {
                throw new AuthException("Este telefone já está cadastrado", 409);
            }
            throw new AuthException("Email ou telefone já cadastrado", 409);
        }
        return findById(id).orElseThrow(() -> new AuthException("Usuário não encontrado", 404));
    }

    @Override
    public User updateProfilePicture(String id, String profilePictureUrl) {
        int changed = jdbc.update("""
                UPDATE "users" SET "profilePictureUrl" = ?, "updatedAt" = CURRENT_TIMESTAMP
                WHERE "id" = ?
                """, profilePictureUrl, id);
        if (changed == 0) {
            throw new AuthException("Usuário não encontrado", 404);
        }
        return findById(id).orElseThrow(() -> new AuthException("Usuário não encontrado", 404));
    }

    @Override
    public void updatePassword(String id, String passwordHash, Instant changedAt) {
        int changed = jdbc.update("""
                UPDATE "users"
                SET "password" = ?, "updatedAt" = ?
                WHERE "id" = ?
                """, passwordHash, Timestamp.from(changedAt), id);
        if (changed == 0) {
            throw new AuthException("Usuário não encontrado", 404);
        }
    }

    @Override
    public User updateStatus(String id, AgentStatus status, Instant changedAt) {
        int changed = jdbc.update("""
                UPDATE "users"
                SET "status" = CAST(? AS "AgentStatus"), "statusChangedAt" = ?, "updatedAt" = CURRENT_TIMESTAMP
                WHERE "id" = ?
                """, status.name(), Timestamp.from(changedAt), id);
        if (changed == 0) {
            throw new AuthException("Usuário não encontrado", 404);
        }
        return findById(id).orElseThrow(() -> new AuthException("Usuário não encontrado", 404));
    }

    @Override
    public User updatePreferences(String id, PreferenceChanges changes) {
        List<String> assignments = new ArrayList<>();
        List<Object> values = new ArrayList<>();
        if (changes.soundEnabled() != null) {
            assignments.add("\"soundEnabled\" = ?");
            values.add(changes.soundEnabled());
        }
        if (changes.desktopNotifications() != null) {
            assignments.add("\"desktopNotifications\" = ?");
            values.add(changes.desktopNotifications());
        }
        if (changes.notificationSound() != null) {
            assignments.add("\"notificationSound\" = ?");
            values.add(changes.notificationSound());
        }
        assignments.add("\"updatedAt\" = CURRENT_TIMESTAMP");
        values.add(id);
        int changed = jdbc.update("UPDATE \"users\" SET " + String.join(", ", assignments) + " WHERE \"id\" = ?", values.toArray());
        if (changed == 0) {
            throw new AuthException("Usuário não encontrado", 404);
        }
        return findById(id).orElseThrow(() -> new AuthException("Usuário não encontrado", 404));
    }

    @Override
    public User createAgent(String name, String email, String passwordHash, String sectorId, Instant statusChangedAt) {
        String id = UUID.randomUUID().toString();
        try {
            jdbc.update("""
                    INSERT INTO "users" ("id", "name", "email", "password", "role", "sectorId",
                                         "statusChangedAt", "updatedAt")
                    VALUES (?, ?, ?, ?, CAST(? AS "Role"), ?, ?, CURRENT_TIMESTAMP)
                    """, id, name, email, passwordHash, Role.AGENT.name(), sectorId,
                    Timestamp.from(statusChangedAt));
        } catch (DuplicateKeyException exception) {
            throw new AuthException("Email já cadastrado", 409);
        }
        return findById(id).orElseThrow(() -> new AuthException("Usuário não encontrado", 404));
    }

    @Override
    public List<User> findAgents() {
        return jdbc.query(USER_SELECT + """
                WHERE u."role" = CAST(? AS "Role")
                ORDER BY u."name" ASC
                """, userRowMapper(), Role.AGENT.name());
    }

    @Override
    public User update(String id, Changes changes, Instant updatedAt) {
        List<String> assignments = new ArrayList<>();
        List<Object> values = new ArrayList<>();
        if (changes.nameProvided()) {
            assignments.add("\"name\" = ?");
            values.add(changes.name());
        }
        if (changes.emailProvided()) {
            assignments.add("\"email\" = ?");
            values.add(changes.email());
        }
        if (changes.passwordProvided()) {
            assignments.add("\"password\" = ?");
            values.add(changes.passwordHash());
        }
        if (changes.roleProvided()) {
            assignments.add("\"role\" = CAST(? AS \"Role\")");
            values.add(changes.role().name());
        }
        if (changes.sectorProvided()) {
            assignments.add("\"sectorId\" = ?");
            values.add(changes.sectorId());
        }
        if (changes.activeProvided()) {
            assignments.add("\"active\" = ?");
            values.add(changes.active());
        }
        assignments.add("\"updatedAt\" = ?");
        values.add(Timestamp.from(updatedAt));
        values.add(id);

        try {
            int changed = jdbc.update("UPDATE \"users\" SET " + String.join(", ", assignments) + " WHERE \"id\" = ?",
                    values.toArray());
            if (changed == 0) {
                throw new AuthException("Usuário não encontrado", 404);
            }
        } catch (DuplicateKeyException exception) {
            throw new AuthException("Email já cadastrado", 409);
        }
        return findById(id).orElseThrow(() -> new AuthException("Usuário não encontrado", 404));
    }

    @Override
    public User deactivate(String id, Instant updatedAt) {
        int changed = jdbc.update("""
                UPDATE "users" SET "active" = false, "updatedAt" = ?
                WHERE "id" = ?
                """, Timestamp.from(updatedAt), id);
        if (changed == 0) {
            throw new AuthException("Usuário não encontrado", 404);
        }
        return findById(id).orElseThrow(() -> new AuthException("Usuário não encontrado", 404));
    }

    private Optional<User> queryOne(String clause, Object parameter) {
        List<User> users = jdbc.query(USER_SELECT + clause, userRowMapper(), parameter);
        return users.stream().findFirst();
    }

    private RowMapper<User> userRowMapper() {
        return (result, rowNumber) -> mapUser(result);
    }

    private User mapUser(ResultSet result) throws SQLException {
        String sectorId = result.getString("sectorId");
        String joinedSectorId = result.getString("joinedSectorId");
        SectorSummary sector = joinedSectorId == null
                ? null
                : new SectorSummary(joinedSectorId, result.getString("sectorName"), result.getString("sectorSlug"));
        return new User(
                result.getString("id"),
                result.getString("name"),
                Role.valueOf(result.getString("role")),
                result.getBoolean("active"),
                result.getString("email"),
                result.getString("password"),
                result.getString("phone"),
                result.getString("company"),
                result.getString("profilePictureUrl"),
                AgentStatus.valueOf(result.getString("status")),
                instant(result.getTimestamp("statusChangedAt")),
                result.getBoolean("soundEnabled"),
                result.getBoolean("desktopNotifications"),
                result.getString("notificationSound"),
                sectorId,
                sector,
                instant(result.getTimestamp("createdAt"))
        );
    }

    private Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }
}
