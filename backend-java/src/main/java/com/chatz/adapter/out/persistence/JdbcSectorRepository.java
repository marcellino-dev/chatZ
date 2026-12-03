package com.chatz.adapter.out.persistence;

import com.chatz.application.ApplicationException;
import com.chatz.domain.sector.Sector;
import com.chatz.domain.sector.SectorRepository;
import com.chatz.domain.sector.SectorRepository.Changes;
import com.chatz.domain.sector.SectorRepository.SectorUser;
import com.chatz.domain.sector.SectorRepository.SectorWithCounts;
import com.chatz.domain.sector.SectorRepository.SectorWithDetails;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcSectorRepository implements SectorRepository {
    private static final String SECTOR_COLUMNS = """
            "id", "name", "slug", "description", "active", "createdAt", "updatedAt"
            """;

    private final JdbcTemplate jdbc;

    public JdbcSectorRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean existsById(String id) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM \"sectors\" WHERE \"id\" = ?)",
                Boolean.class,
                id
        ));
    }

    @Override
    public boolean existsBySlug(String slug) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM \"sectors\" WHERE \"slug\" = ?)",
                Boolean.class,
                slug
        ));
    }

    @Override
    public List<SectorWithCounts> findAll(boolean onlyActive) {
        String filter = onlyActive ? "WHERE s.\"active\" = true" : "";
        String sql = """
                SELECT s."id", s."name", s."slug", s."description", s."active",
                       s."createdAt", s."updatedAt",
                       (SELECT COUNT(*) FROM "users" u WHERE u."sectorId" = s."id") AS "usersCount",
                       (SELECT COUNT(*) FROM "tickets" t WHERE t."sectorId" = s."id") AS "ticketsCount"
                FROM "sectors" s
                """ + filter + " ORDER BY s.\"name\" ASC";
        return jdbc.query(sql, (result, row) -> new SectorWithCounts(
                mapSector(result),
                result.getLong("usersCount"),
                result.getLong("ticketsCount")
        ));
    }

    @Override
    public Optional<Sector> findById(String id) {
        List<Sector> sectors = jdbc.query(
                "SELECT " + SECTOR_COLUMNS + " FROM \"sectors\" WHERE \"id\" = ?",
                (result, row) -> mapSector(result),
                id
        );
        return sectors.stream().findFirst();
    }

    @Override
    public SectorWithDetails findDetails(String id) {
        Optional<Sector> sector = findById(id);
        if (sector.isEmpty()) {
            return null;
        }
        List<SectorUser> users = jdbc.query("""
                SELECT "id", "name", "email", "role"::text AS "role", "active"
                FROM "users"
                WHERE "sectorId" = ?
                ORDER BY "name" ASC
                """, (result, row) -> new SectorUser(
                result.getString("id"),
                result.getString("name"),
                result.getString("email"),
                result.getString("role"),
                result.getBoolean("active")
        ), id);
        long tickets = jdbc.queryForObject(
                "SELECT COUNT(*) FROM \"tickets\" WHERE \"sectorId\" = ?",
                Long.class,
                id
        );
        return new SectorWithDetails(sector.get(), users, tickets);
    }

    @Override
    public Sector create(String name, String slug, String description) {
        String id = UUID.randomUUID().toString();
        try {
            jdbc.update("""
                    INSERT INTO "sectors" ("id", "name", "slug", "description", "updatedAt")
                    VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)
                    """, id, name, slug, description);
        } catch (DuplicateKeyException exception) {
            throw new ApplicationException("Já existe um setor com esse slug", 409);
        }
        return findById(id).orElseThrow(() -> new ApplicationException("Setor não encontrado", 404));
    }

    @Override
    public Sector update(String id, Changes changes) {
        List<String> assignments = new ArrayList<>();
        List<Object> values = new ArrayList<>();
        if (changes.nameProvided()) {
            assignments.add("\"name\" = ?");
            values.add(changes.name());
        }
        if (changes.descriptionProvided()) {
            assignments.add("\"description\" = ?");
            values.add(changes.description());
        }
        if (changes.activeProvided()) {
            assignments.add("\"active\" = ?");
            values.add(changes.active());
        }
        assignments.add("\"updatedAt\" = CURRENT_TIMESTAMP");
        values.add(id);
        int changed = jdbc.update("UPDATE \"sectors\" SET " + String.join(", ", assignments) + " WHERE \"id\" = ?",
                values.toArray());
        if (changed == 0) {
            throw new ApplicationException("Setor não encontrado", 404);
        }
        return findById(id).orElseThrow(() -> new ApplicationException("Setor não encontrado", 404));
    }

    @Override
    public long countUsers(String id) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM \"users\" WHERE \"sectorId\" = ?",
                Long.class,
                id
        );
        return count == null ? 0 : count;
    }

    @Override
    public Sector deactivate(String id) {
        int changed = jdbc.update("""
                UPDATE "sectors" SET "active" = false, "updatedAt" = CURRENT_TIMESTAMP
                WHERE "id" = ?
                """, id);
        if (changed == 0) {
            throw new ApplicationException("Setor não encontrado", 404);
        }
        return findById(id).orElseThrow(() -> new ApplicationException("Setor não encontrado", 404));
    }

    private Sector mapSector(ResultSet result) throws SQLException {
        Timestamp createdAt = result.getTimestamp("createdAt");
        Timestamp updatedAt = result.getTimestamp("updatedAt");
        return new Sector(
                result.getString("id"),
                result.getString("name"),
                result.getString("slug"),
                result.getString("description"),
                result.getBoolean("active"),
                createdAt == null ? null : createdAt.toInstant(),
                updatedAt == null ? null : updatedAt.toInstant()
        );
    }
}
