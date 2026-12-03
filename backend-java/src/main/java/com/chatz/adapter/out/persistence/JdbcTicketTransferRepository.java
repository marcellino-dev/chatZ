package com.chatz.adapter.out.persistence;

import com.chatz.application.ApplicationException;
import com.chatz.domain.ticket.TicketStatus;
import com.chatz.domain.ticket.TicketTransfer;
import com.chatz.domain.ticket.TicketTransferRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcTicketTransferRepository implements TicketTransferRepository {
    private static final String TRANSFER_SELECT = """
            SELECT tr."id", tr."reason", tr."ticketId", tr."fromUserId", tr."toUserId",
                   tr."toSectorId", tr."createdAt",
                   fu."id" AS "from_id", fu."name" AS "from_name", fu."role"::text AS "from_role",
                   tu."id" AS "to_id", tu."name" AS "to_name", tu."role"::text AS "to_role",
                   s."id" AS "sector_id", s."name" AS "sector_name", s."slug" AS "sector_slug"
            FROM "transfers" tr
            JOIN "users" fu ON fu."id" = tr."fromUserId"
            LEFT JOIN "users" tu ON tu."id" = tr."toUserId"
            LEFT JOIN "sectors" s ON s."id" = tr."toSectorId"
            """;

    private final JdbcTemplate jdbc;
    private final JdbcAgentTicketSessionManager sessions;

    public JdbcTicketTransferRepository(JdbcTemplate jdbc, JdbcAgentTicketSessionManager sessions) {
        this.jdbc = jdbc;
        this.sessions = sessions;
    }

    @Override
    public Optional<TransferUser> findUser(String id) {
        return jdbc.query("""
                SELECT "id", "role"::text AS "role", "active"
                FROM "users" WHERE "id" = ?
                """, (result, row) -> new TransferUser(result.getString("id"),
                result.getString("role"), result.getBoolean("active")), id).stream().findFirst();
    }

    @Override
    public Optional<TransferSector> findSector(String id) {
        return jdbc.query("""
                SELECT "id", "name", "active" FROM "sectors" WHERE "id" = ?
                """, (result, row) -> new TransferSector(result.getString("id"),
                result.getString("name"), result.getBoolean("active")), id).stream().findFirst();
    }

    @Override
    @Transactional
    public TicketTransfer transferToUser(String ticketId, String fromUserId, String toUserId,
                                         String currentAgentId, String reason) {
        ensureOpenTicket(ticketId, currentAgentId);
        sessions.end(ticketId, currentAgentId);
        jdbc.update("""
                UPDATE "tickets" SET "agentId" = ?, "status" = CAST(? AS "TicketStatus"),
                    "updatedAt" = CURRENT_TIMESTAMP
                WHERE "id" = ?
                """, toUserId, TicketStatus.IN_PROGRESS.name(), ticketId);
        sessions.start(ticketId, toUserId);
        jdbc.update("""
                UPDATE "conversations" SET "state" = CAST(? AS "BotState"), "updatedAt" = CURRENT_TIMESTAMP
                WHERE "ticketId" = ?
                """, "IN_ATTENDANCE", ticketId);
        return createTransfer(ticketId, fromUserId, toUserId, null, reason);
    }

    @Override
    @Transactional
    public TicketTransfer transferToSector(String ticketId, String fromUserId, String toSectorId,
                                           String currentAgentId, String reason) {
        ensureOpenTicket(ticketId, currentAgentId);
        sessions.end(ticketId, currentAgentId);
        jdbc.update("""
                UPDATE "tickets" SET "sectorId" = ?, "agentId" = NULL, "requestedAgentId" = NULL,
                    "status" = CAST(? AS "TicketStatus"), "updatedAt" = CURRENT_TIMESTAMP
                WHERE "id" = ?
                """, toSectorId, TicketStatus.WAITING.name(), ticketId);
        return createTransfer(ticketId, fromUserId, null, toSectorId, reason);
    }

    @Override
    public List<TicketTransfer> findByTicket(String ticketId) {
        return jdbc.query(TRANSFER_SELECT + """
                WHERE tr."ticketId" = ? ORDER BY tr."createdAt" DESC
                """, (result, row) -> mapTransfer(result), ticketId);
    }

    private void ensureOpenTicket(String ticketId, String currentAgentId) {
        List<TicketState> rows = jdbc.query("""
                SELECT "agentId", "status"::text AS "status"
                FROM "tickets" WHERE "id" = ? FOR UPDATE
                """, (result, row) -> new TicketState(result.getString("agentId"),
                TicketStatus.valueOf(result.getString("status"))), ticketId);
        if (rows.isEmpty()) {
            throw new ApplicationException("Ticket não encontrado", 404);
        }
        TicketState state = rows.get(0);
        if (!java.util.Objects.equals(state.agentId(), currentAgentId)
                || state.status() == TicketStatus.CLOSED || state.status() == TicketStatus.RESOLVED) {
            throw new ApplicationException("O ticket foi alterado ou não pode mais ser transferido", 409);
        }
    }

    private TicketTransfer createTransfer(String ticketId, String fromUserId, String toUserId,
                                          String toSectorId, String reason) {
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO "transfers" ("id", "reason", "ticketId", "fromUserId", "toUserId", "toSectorId")
                VALUES (?, ?, ?, ?, ?, ?)
                """, id, reason, ticketId, fromUserId, toUserId, toSectorId);
        return jdbc.query(TRANSFER_SELECT + " WHERE tr.\"id\" = ?",
                (result, row) -> mapTransfer(result), id).stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("Ticket transfer was not persisted"));
    }

    private TicketTransfer mapTransfer(java.sql.ResultSet result) throws java.sql.SQLException {
        TicketTransfer.UserSummary toUser = result.getString("to_id") == null ? null
                : new TicketTransfer.UserSummary(result.getString("to_id"), result.getString("to_name"),
                result.getString("to_role"));
        TicketTransfer.SectorSummary sector = result.getString("sector_id") == null ? null
                : new TicketTransfer.SectorSummary(result.getString("sector_id"), result.getString("sector_name"),
                result.getString("sector_slug"));
        return new TicketTransfer(result.getString("id"), result.getString("reason"),
                result.getString("ticketId"), result.getString("fromUserId"), result.getString("toUserId"),
                result.getString("toSectorId"), result.getTimestamp("createdAt").toInstant(),
                new TicketTransfer.UserSummary(result.getString("from_id"), result.getString("from_name"),
                        result.getString("from_role")), toUser, sector);
    }

    private record TicketState(String agentId, TicketStatus status) {
    }
}
