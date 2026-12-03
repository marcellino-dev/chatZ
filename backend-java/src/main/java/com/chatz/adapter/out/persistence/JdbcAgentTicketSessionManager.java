package com.chatz.adapter.out.persistence;

import com.chatz.domain.auth.Role;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
public class JdbcAgentTicketSessionManager {
    private final JdbcTemplate jdbc;

    public JdbcAgentTicketSessionManager(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void start(String ticketId, String agentId) {
        List<String> roles = jdbc.query("""
                SELECT "role"::text FROM "users" WHERE "id" = ?
                """, (result, row) -> result.getString(1), agentId);
        if (roles.isEmpty() || !Role.AGENT.name().equals(roles.get(0))) {
            return;
        }
        List<String> active = jdbc.query("""
                SELECT "agentId" FROM "agent_ticket_sessions"
                WHERE "ticketId" = ? AND "endedAt" IS NULL
                """, (result, row) -> result.getString("agentId"), ticketId);
        if (!active.isEmpty()) {
            if (agentId.equals(active.get(0))) {
                return;
            }
            end(ticketId, active.get(0));
        }
        jdbc.update("""
                INSERT INTO "agent_ticket_sessions" ("id", "ticketId", "agentId")
                VALUES (?, ?, ?)
                """, UUID.randomUUID().toString(), ticketId, agentId);
    }

    public void end(String ticketId, String agentId) {
        if (agentId == null) {
            return;
        }
        jdbc.update("""
                UPDATE "agent_ticket_sessions" SET "endedAt" = CURRENT_TIMESTAMP
                WHERE "ticketId" = ? AND "agentId" = ? AND "endedAt" IS NULL
                """, ticketId, agentId);
    }
}
