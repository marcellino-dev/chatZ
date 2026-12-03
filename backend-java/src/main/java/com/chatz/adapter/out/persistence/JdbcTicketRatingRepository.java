package com.chatz.adapter.out.persistence;

import com.chatz.domain.performance.TicketRatingRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcTicketRatingRepository implements TicketRatingRepository {
    private final JdbcTemplate jdbc;

    public JdbcTicketRatingRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<TicketRating> findByProtocol(String protocol) {
        return jdbc.query("""
                SELECT r."id", r."protocol", r."score", c."phone"
                FROM "ticket_ratings" r
                JOIN "tickets" t ON t."id" = r."ticketId"
                JOIN "users" c ON c."id" = t."clientId"
                WHERE r."protocol" = ?
                """, (result, row) -> new TicketRating(result.getString("id"), result.getString("protocol"),
                (Integer) result.getObject("score"), result.getString("phone")), protocol).stream().findFirst();
    }

    @Override
    public List<TicketRating> findPendingByPhone(String normalizedPhone) {
        return jdbc.query("""
                SELECT r."id", r."protocol", r."score", c."phone"
                FROM "ticket_ratings" r
                JOIN "tickets" t ON t."id" = r."ticketId"
                JOIN "users" c ON c."id" = t."clientId"
                WHERE r."score" IS NULL AND regexp_replace(COALESCE(c."phone", ''), '\\D', '', 'g') = ?
                ORDER BY r."requestedAt" DESC
                """, (result, row) -> new TicketRating(result.getString("id"), result.getString("protocol"),
                (Integer) result.getObject("score"), result.getString("phone")), normalizedPhone);
    }

    @Override
    public boolean createPending(String ticketId, String agentId, String protocol, Instant requestedAt) {
        return jdbc.update("""
                INSERT INTO "ticket_ratings" ("id", "ticketId", "agentId", "protocol", "requestedAt")
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT ("ticketId") DO NOTHING
                """, UUID.randomUUID().toString(), ticketId, agentId, protocol, Timestamp.from(requestedAt)) == 1;
    }

    @Override
    public boolean recordScore(String ratingId, int score, Instant receivedAt) {
        return jdbc.update("""
                UPDATE "ticket_ratings" SET "score" = ?, "receivedAt" = ?
                WHERE "id" = ? AND "score" IS NULL
                """, score, Timestamp.from(receivedAt), ratingId) == 1;
    }

    @Override
    public Optional<RatingRequest> findRequest(String ticketId) {
        return jdbc.query("""
                SELECT t."id", t."agentId", t."channel"::text AS "channel", c."phone"
                FROM "tickets" t JOIN "users" c ON c."id" = t."clientId"
                WHERE t."id" = ?
                """, (result, row) -> new RatingRequest(result.getString("id"), result.getString("agentId"),
                result.getString("channel"), result.getString("phone")), ticketId).stream().findFirst();
    }
}
