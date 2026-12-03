package com.chatz.adapter.out.persistence;

import com.chatz.domain.performance.PerformanceRepository;
import com.chatz.domain.performance.PerformanceRepository.RecentActivity;
import com.chatz.domain.performance.PerformanceRepository.Session;
import com.chatz.domain.performance.PerformanceRepository.TicketCounts;
import com.chatz.domain.ticket.TicketStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

@Repository
public class JdbcPerformanceRepository implements PerformanceRepository {
    private final JdbcTemplate jdbc;

    public JdbcPerformanceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Session> sessionsStarted(String agentId, Instant from, Instant to) {
        return jdbc.query("""
                SELECT "assignedAt", "endedAt" FROM "agent_ticket_sessions"
                WHERE "agentId" = ? AND "assignedAt" >= ? AND "assignedAt" < ?
                """, (result, row) -> new Session(result.getTimestamp("assignedAt").toInstant(),
                instant(result.getTimestamp("endedAt"))),
                agentId, Timestamp.from(from), Timestamp.from(to));
    }

    @Override
    public List<Session> sessionsOverlapping(String agentId, Instant from, Instant to) {
        return jdbc.query("""
                SELECT "assignedAt", "endedAt" FROM "agent_ticket_sessions"
                WHERE "agentId" = ? AND "assignedAt" < ?
                  AND ("endedAt" IS NULL OR "endedAt" >= ?)
                """, (result, row) -> new Session(result.getTimestamp("assignedAt").toInstant(),
                instant(result.getTimestamp("endedAt"))),
                agentId, Timestamp.from(to), Timestamp.from(from));
    }

    @Override
    public List<Integer> ratingsReceived(String agentId, Instant from, Instant to) {
        return jdbc.query("""
                SELECT "score" FROM "ticket_ratings"
                WHERE "agentId" = ? AND "receivedAt" >= ? AND "receivedAt" < ? AND "score" IS NOT NULL
                """, (result, row) -> result.getInt("score"),
                agentId, Timestamp.from(from), Timestamp.from(to));
    }

    @Override
    public TicketCounts ticketCounts(String agentId) {
        return jdbc.queryForObject("""
                SELECT COUNT(DISTINCT t."id") AS "total",
                       COUNT(DISTINCT t."id") FILTER (WHERE t."status" IN ('RESOLVED', 'CLOSED')) AS "resolved"
                FROM "tickets" t
                LEFT JOIN "agent_ticket_sessions" s ON s."ticketId" = t."id"
                WHERE t."agentId" = ? OR s."agentId" = ?
                """, (result, row) -> new TicketCounts(result.getLong("total"), result.getLong("resolved")),
                agentId, agentId);
    }

    @Override
    public List<Session> completedSessions(String agentId) {
        return jdbc.query("""
                SELECT "assignedAt", "endedAt" FROM "agent_ticket_sessions"
                WHERE "agentId" = ? AND "endedAt" IS NOT NULL
                """, (result, row) -> new Session(result.getTimestamp("assignedAt").toInstant(),
                result.getTimestamp("endedAt").toInstant()), agentId);
    }

    @Override
    public List<RecentActivity> recent(String agentId, int limit) {
        return jdbc.query("""
                SELECT s."id", s."assignedAt", s."endedAt", t."subject",
                       t."status"::text AS "status", c."name" AS "client_name",
                       c."profilePictureUrl" AS "client_picture"
                FROM "agent_ticket_sessions" s
                JOIN "tickets" t ON t."id" = s."ticketId"
                JOIN "users" c ON c."id" = t."clientId"
                WHERE s."agentId" = ?
                ORDER BY s."assignedAt" DESC LIMIT ?
                """, (result, row) -> new RecentActivity(result.getString("id"),
                result.getTimestamp("assignedAt").toInstant(), instant(result.getTimestamp("endedAt")),
                result.getString("client_name"), result.getString("client_picture"),
                result.getString("subject"), TicketStatus.valueOf(result.getString("status"))),
                agentId, limit);
    }

    private Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }
}
