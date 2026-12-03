package com.chatz.adapter.out.persistence;

import com.chatz.domain.bot.BotRepository;
import com.chatz.domain.bot.BotRepository.Agent;
import com.chatz.domain.bot.Conversation;
import com.chatz.domain.sector.Sector;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcBotRepository implements BotRepository {
    private final JdbcTemplate jdbc;

    public JdbcBotRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Conversation> findConversation(String phone) {
        return jdbc.query("""
                SELECT "id", "phone", "state"::text AS "state", "sectorId", "ticketId"
                FROM "conversations" WHERE "phone" = ?
                """, (result, row) -> new Conversation(result.getString("id"), result.getString("phone"),
                result.getString("state"), result.getString("sectorId"), result.getString("ticketId")),
                phone).stream().findFirst();
    }

    @Override
    public Conversation createConversation(String phone) {
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO "conversations" ("id", "phone", "state", "updatedAt")
                VALUES (?, ?, CAST(? AS "BotState"), CURRENT_TIMESTAMP)
                """, id, phone, "WAITING_SECTOR");
        return findConversation(phone).orElseThrow(() -> new IllegalStateException("Conversation was not persisted"));
    }

    @Override
    public void updateConversation(String id, String state, String sectorId, String ticketId) {
        jdbc.update("""
                UPDATE "conversations" SET "state" = CAST(? AS "BotState"), "sectorId" = ?,
                    "ticketId" = ?, "context" = NULL, "updatedAt" = CURRENT_TIMESTAMP
                WHERE "id" = ?
                """, state, sectorId, ticketId, id);
    }

    @Override
    public List<Sector> findActiveSectors() {
        return jdbc.query("""
                SELECT "id", "name", "slug", "description", "active", "createdAt", "updatedAt"
                FROM "sectors" WHERE "active" = TRUE ORDER BY "name" ASC
                """, (result, row) -> new Sector(result.getString("id"), result.getString("name"),
                result.getString("slug"), result.getString("description"), result.getBoolean("active"),
                instant(result.getTimestamp("createdAt")), instant(result.getTimestamp("updatedAt"))));
    }

    @Override
    public Optional<Sector> findSector(String id) {
        return jdbc.query("""
                SELECT "id", "name", "slug", "description", "active", "createdAt", "updatedAt"
                FROM "sectors" WHERE "id" = ?
                """, (result, row) -> new Sector(result.getString("id"), result.getString("name"),
                result.getString("slug"), result.getString("description"), result.getBoolean("active"),
                instant(result.getTimestamp("createdAt")), instant(result.getTimestamp("updatedAt"))),
                id).stream().findFirst();
    }

    @Override
    public List<Agent> findActiveAgents(String sectorId) {
        return jdbc.query("""
                SELECT "id", "name" FROM "users"
                WHERE "role" = 'AGENT' AND "active" = TRUE AND "sectorId" = ?
                ORDER BY "name" ASC
                """, (result, row) -> new Agent(result.getString("id"), result.getString("name")), sectorId);
    }

    private java.time.Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }
}
