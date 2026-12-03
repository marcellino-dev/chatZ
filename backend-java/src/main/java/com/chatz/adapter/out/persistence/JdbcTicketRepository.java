package com.chatz.adapter.out.persistence;

import com.chatz.application.ApplicationException;
import com.chatz.domain.auth.Role;
import com.chatz.domain.ticket.Ticket;
import com.chatz.domain.ticket.TicketChannel;
import com.chatz.domain.ticket.TicketPriority;
import com.chatz.domain.ticket.TicketRepository;
import com.chatz.domain.ticket.TicketRepository.TicketFilter;
import com.chatz.domain.ticket.TicketStatus;
import com.chatz.domain.ticket.TicketView;
import com.chatz.domain.ticket.TicketHistoryView;
import com.chatz.domain.ticket.TicketRepository.TicketHistoryFilter;
import com.chatz.domain.ticket.TicketView.Participant;
import com.chatz.domain.ticket.TicketView.SectorRef;
import com.chatz.domain.ticket.TicketView.TagRef;
import com.chatz.domain.ticket.TicketView.UserRef;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcTicketRepository implements TicketRepository {
    private static final String TICKET_SELECT = """
            SELECT t."id" AS "ticket_id", t."subject", t."status"::text AS "ticket_status",
                   t."priority"::text AS "ticket_priority", t."channel"::text AS "ticket_channel",
                   t."sectorId" AS "ticket_sector_id", t."clientId" AS "ticket_client_id",
                   t."requestedAgentId" AS "ticket_requested_agent_id", t."requestedAnyAgent",
                   t."agentId" AS "ticket_agent_id", t."createdAt" AS "ticket_created_at",
                   t."updatedAt" AS "ticket_updated_at", t."closedAt" AS "ticket_closed_at",
                   s."id" AS "sector_id", s."name" AS "sector_name", s."slug" AS "sector_slug",
                   c."id" AS "client_id", c."name" AS "client_name", c."email" AS "client_email",
                   c."company" AS "client_company", c."phone" AS "client_phone",
                   c."role"::text AS "client_role", c."profilePictureUrl" AS "client_picture",
                   a."id" AS "agent_id", a."name" AS "agent_name", a."email" AS "agent_email",
                   a."role"::text AS "agent_role", a."profilePictureUrl" AS "agent_picture",
                   r."id" AS "requested_id", r."name" AS "requested_name", r."email" AS "requested_email",
                   r."role"::text AS "requested_role", r."profilePictureUrl" AS "requested_picture",
                   (SELECT COUNT(*) FROM "messages" m WHERE m."ticketId" = t."id") AS "message_count"
            FROM "tickets" t
            JOIN "sectors" s ON s."id" = t."sectorId"
            JOIN "users" c ON c."id" = t."clientId"
            LEFT JOIN "users" a ON a."id" = t."agentId"
            LEFT JOIN "users" r ON r."id" = t."requestedAgentId"
            """;

    private final JdbcTemplate jdbc;
    private final JdbcAgentTicketSessionManager sessions;

    public JdbcTicketRepository(JdbcTemplate jdbc, JdbcAgentTicketSessionManager sessions) {
        this.jdbc = jdbc;
        this.sessions = sessions;
    }

    @Override
    public Ticket create(String subject, TicketPriority priority, String sectorId, String clientId) {
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO "tickets" ("id", "subject", "priority", "channel", "sectorId", "clientId", "updatedAt")
                VALUES (?, ?, CAST(? AS "TicketPriority"), CAST(? AS "TicketChannel"), ?, ?, CURRENT_TIMESTAMP)
                """, id, subject, (priority == null ? TicketPriority.MEDIUM : priority).name(),
                TicketChannel.WEB.name(), sectorId, clientId);
        return findById(id).orElseThrow(() -> new ApplicationException("Ticket não encontrado", 404));
    }

    @Override
    public Optional<Ticket> findById(String id) {
        List<Ticket> tickets = jdbc.query("""
                SELECT "id", "subject", "status"::text AS "status", "priority"::text AS "priority",
                       "channel"::text AS "channel", "sectorId", "clientId", "requestedAgentId",
                       "requestedAnyAgent", "agentId", "createdAt", "updatedAt", "closedAt"
                FROM "tickets" WHERE "id" = ?
                """, (result, row) -> mapTicket(result), id);
        return tickets.stream().findFirst();
    }

    @Override
    public Optional<Ticket> findConversationTicket(String phone, String clientId) {
        List<Ticket> found = jdbc.query("""
                SELECT t."id", t."subject", t."status"::text AS "status", t."priority"::text AS "priority",
                       t."channel"::text AS "channel", t."sectorId", t."clientId", t."requestedAgentId",
                       t."requestedAnyAgent", t."agentId", t."createdAt", t."updatedAt", t."closedAt"
                FROM "conversations" c JOIN "tickets" t ON t."id" = c."ticketId"
                WHERE c."phone" = ? AND t."clientId" = ?
                  AND t."status" IN ('WAITING', 'IN_PROGRESS', 'TRANSFERRED')
                LIMIT 1
                """, (result, row) -> mapTicket(result), phone, clientId);
        return found.stream().findFirst();
    }

    @Override
    public List<Ticket> findActiveTickets(String clientId) {
        return jdbc.query("""
                SELECT "id", "subject", "status"::text AS "status", "priority"::text AS "priority",
                       "channel"::text AS "channel", "sectorId", "clientId", "requestedAgentId",
                       "requestedAnyAgent", "agentId", "createdAt", "updatedAt", "closedAt"
                FROM "tickets"
                WHERE "clientId" = ? AND "status" IN ('WAITING', 'IN_PROGRESS', 'TRANSFERRED')
                ORDER BY "updatedAt" DESC
                """, (result, row) -> mapTicket(result), clientId);
    }

    @Override
    @Transactional
    public Ticket createDirectConversation(String subject, String sectorId, String clientId, String agentId) {
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO "tickets" ("id", "subject", "status", "priority", "channel",
                    "sectorId", "clientId", "agentId", "updatedAt")
                VALUES (?, ?, CAST(? AS "TicketStatus"), CAST(? AS "TicketPriority"),
                    CAST(? AS "TicketChannel"), ?, ?, ?, CURRENT_TIMESTAMP)
                """, id, subject, TicketStatus.IN_PROGRESS.name(), TicketPriority.MEDIUM.name(),
                TicketChannel.WHATSAPP.name(), sectorId, clientId, agentId);
        sessions.start(id, agentId);
        upsertConversationForTicket(sectorId, id, null);
        return findById(id).orElseThrow(() -> new ApplicationException("Ticket não encontrado", 404));
    }

    @Override
    public Ticket createIncomingConversation(String subject, String sectorId, String clientId,
                                             String requestedAgentId, boolean requestedAnyAgent) {
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO "tickets" ("id", "subject", "status", "priority", "channel", "sectorId",
                    "clientId", "requestedAgentId", "requestedAnyAgent", "updatedAt")
                VALUES (?, ?, CAST(? AS "TicketStatus"), CAST(? AS "TicketPriority"),
                    CAST(? AS "TicketChannel"), ?, ?, ?, ?, CURRENT_TIMESTAMP)
                """, id, subject, TicketStatus.WAITING.name(), TicketPriority.MEDIUM.name(),
                TicketChannel.WHATSAPP.name(), sectorId, clientId, requestedAgentId, requestedAnyAgent);
        return findById(id).orElseThrow(() -> new ApplicationException("Ticket não encontrado", 404));
    }

    @Override
    public void upsertConversation(String phone, String sectorId, String ticketId) {
        upsertConversationForTicket(sectorId, ticketId, phone);
    }

    private void upsertConversationForTicket(String sectorId, String ticketId, String phone) {
        String resolvedPhone = phone;
        if (resolvedPhone == null) {
            resolvedPhone = jdbc.queryForObject("""
                    SELECT "phone" FROM "users" u
                    JOIN "tickets" t ON t."clientId" = u."id"
                    WHERE t."id" = ?
                    """, String.class, ticketId);
        }
        jdbc.update("""
                INSERT INTO "conversations" ("id", "phone", "state", "sectorId", "ticketId", "updatedAt")
                VALUES (?, ?, CAST(? AS "BotState"), ?, ?, CURRENT_TIMESTAMP)
                ON CONFLICT ("phone") DO UPDATE SET
                    "state" = CAST(? AS "BotState"), "sectorId" = EXCLUDED."sectorId",
                    "ticketId" = EXCLUDED."ticketId", "updatedAt" = CURRENT_TIMESTAMP
                """, UUID.randomUUID().toString(), resolvedPhone, "IN_ATTENDANCE",
                sectorId, ticketId, "IN_ATTENDANCE");
    }

    @Override
    public Optional<TicketView> findView(String id, boolean includeTags, boolean includeMessageCount) {
        List<TicketRow> rows = jdbc.query(TICKET_SELECT + " WHERE t.\"id\" = ?",
                (result, row) -> mapRow(result), id);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(buildViews(rows, includeTags, includeMessageCount).get(0));
    }

    @Override
    public List<TicketView> findViews(TicketFilter filter) {
        if (filter.role() == Role.AGENT && filter.status() != null
                && filter.status() != TicketStatus.WAITING && filter.status() != TicketStatus.IN_PROGRESS) {
            return List.of();
        }
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> parameters = new ArrayList<>();

        if (filter.role() == Role.CLIENT) {
            where.append(" AND t.\"clientId\" = ?");
            parameters.add(filter.userId());
        } else if (filter.role() == Role.AGENT) {
            if (filter.mine()) {
                where.append(" AND t.\"agentId\" = ?");
                parameters.add(filter.userId());
            } else {
                where.append("""
                         AND (
                           t."agentId" = ?
                           OR EXISTS (SELECT 1 FROM "ticket_participants" p
                                      WHERE p."ticketId" = t."id" AND p."userId" = ?)
                           OR (t."sectorId" = ? AND t."agentId" IS NULL
                               AND t."requestedAgentId" IS NULL AND t."status" = 'WAITING')
                           OR (t."sectorId" = ? AND t."agentId" IS NULL
                               AND t."requestedAgentId" = ? AND t."status" = 'WAITING')
                         )
                        """);
                parameters.add(filter.userId());
                parameters.add(filter.userId());
                parameters.add(filter.sectorId());
                parameters.add(filter.sectorId());
                parameters.add(filter.userId());
            }
        }

        if (filter.role() == Role.AGENT) {
            if (filter.status() == null) {
                where.append(" AND t.\"status\" IN ('WAITING', 'IN_PROGRESS')");
            } else {
                where.append(" AND t.\"status\" = CAST(? AS \"TicketStatus\")");
                parameters.add(filter.status().name());
            }
        } else if (filter.status() != null) {
            where.append(" AND t.\"status\" = CAST(? AS \"TicketStatus\")");
            parameters.add(filter.status().name());
        }
        if (filter.priority() != null) {
            where.append(" AND t.\"priority\" = CAST(? AS \"TicketPriority\")");
            parameters.add(filter.priority().name());
        }
        if (filter.filterSectorId() != null) {
            where.append(" AND t.\"sectorId\" = ?");
            parameters.add(filter.filterSectorId());
        }

        where.append(" ORDER BY t.\"priority\" DESC, t.\"createdAt\" ASC");
        List<TicketRow> rows = jdbc.query(TICKET_SELECT + where, (result, row) -> mapRow(result), parameters.toArray());
        return buildViews(rows, filter.role() != Role.CLIENT, true);
    }

    @Override
    public List<TicketHistoryView> findHistoryViews(TicketHistoryFilter filter) {
        StringBuilder where = new StringBuilder(" WHERE t.\"status\" IN ('RESOLVED', 'CLOSED')");
        List<Object> parameters = new ArrayList<>();
        if (filter.role() == Role.AGENT) {
            where.append(" AND t.\"agentId\" = ?");
            parameters.add(filter.userId());
        } else if (filter.agentId() != null) {
            where.append(" AND t.\"agentId\" = ?");
            parameters.add(filter.agentId());
        }

        if (filter.query() != null) {
            String pattern = "%" + filter.query() + "%";
            where.append("""
                     AND (
                       t."subject" LIKE ?
                       OR c."name" LIKE ?
                       OR c."phone" LIKE ?
                    """);
            parameters.add(pattern);
            parameters.add(pattern);
            parameters.add(pattern);
            if (filter.role() == Role.ADMIN) {
                where.append(" OR a.\"name\" LIKE ?");
                parameters.add(pattern);
            }
            where.append(")");
        }
        where.append(" ORDER BY t.\"closedAt\" DESC, t.\"updatedAt\" DESC");

        List<TicketRow> rows = jdbc.query(TICKET_SELECT + where,
                (result, row) -> mapRow(result), parameters.toArray());
        List<TicketView> views = buildViews(rows, true, true);
        if (views.isEmpty()) {
            return List.of();
        }
        Map<String, String> lastMessages = loadLastMessages(
                views.stream().map(view -> view.ticket().id()).toList());
        return views.stream().map(view -> new TicketHistoryView(
                view, lastMessages.get(view.ticket().id()))).toList();
    }

    @Override
    @Transactional
    public int claimForAgent(String ticketId, String agentId, String sectorId, String requestedAgentId) {
        int updated = jdbc.update("""
                UPDATE "tickets"
                SET "agentId" = ?, "status" = CAST(? AS "TicketStatus"), "updatedAt" = CURRENT_TIMESTAMP
                WHERE "id" = ? AND "agentId" IS NULL
                  AND "status" = CAST(? AS "TicketStatus")
                  AND "sectorId" = ? AND "requestedAgentId" IS NOT DISTINCT FROM ?
                """, agentId, TicketStatus.IN_PROGRESS.name(), ticketId, TicketStatus.WAITING.name(),
                sectorId, requestedAgentId);
        if (updated > 0) {
            sessions.start(ticketId, agentId);
            jdbc.update("""
                    UPDATE "conversations" SET "state" = CAST(? AS "BotState"), "updatedAt" = CURRENT_TIMESTAMP
                    WHERE "ticketId" = ?
                    """, "IN_ATTENDANCE", ticketId);
        }
        return updated;
    }

    @Override
    @Transactional
    public void assignByAdmin(String ticketId, String newAgentId) {
        Ticket current = findById(ticketId)
                .orElseThrow(() -> new ApplicationException("Ticket não encontrado", 404));
        sessions.end(ticketId, current.agentId());
        jdbc.update("""
                UPDATE "tickets"
                SET "agentId" = ?, "status" = CAST(? AS "TicketStatus"), "updatedAt" = CURRENT_TIMESTAMP
                WHERE "id" = ?
                """, newAgentId, TicketStatus.IN_PROGRESS.name(), ticketId);
        sessions.start(ticketId, newAgentId);
        jdbc.update("""
                UPDATE "conversations" SET "state" = CAST(? AS "BotState"), "updatedAt" = CURRENT_TIMESTAMP
                WHERE "ticketId" = ?
                """, "IN_ATTENDANCE", ticketId);
    }

    @Override
    @Transactional
    public Ticket updateStatus(String ticketId, TicketStatus status, Instant closedAt) {
        Ticket before = findById(ticketId)
                .orElseThrow(() -> new ApplicationException("Ticket não encontrado", 404));
        int changed = jdbc.update("""
                UPDATE "tickets" SET "status" = CAST(? AS "TicketStatus"),
                    "closedAt" = ?, "updatedAt" = CURRENT_TIMESTAMP
                WHERE "id" = ?
                """, status.name(), closedAt == null ? null : Timestamp.from(closedAt), ticketId);
        if (changed == 0) {
            throw new ApplicationException("Ticket não encontrado", 404);
        }
        if (closedAt != null) {
            sessions.end(ticketId, before.agentId());
            jdbc.update("""
                    UPDATE "conversations" SET "state" = CAST(? AS "BotState"), "updatedAt" = CURRENT_TIMESTAMP
                    WHERE "ticketId" = ?
                    """, "CLOSED", ticketId);
        } else if (before.agentId() != null) {
            sessions.start(ticketId, before.agentId());
        }
        return findById(ticketId).orElseThrow(() -> new ApplicationException("Ticket não encontrado", 404));
    }

    @Override
    public Ticket updatePriority(String ticketId, TicketPriority priority) {
        int changed = jdbc.update("""
                UPDATE "tickets" SET "priority" = CAST(? AS "TicketPriority"), "updatedAt" = CURRENT_TIMESTAMP
                WHERE "id" = ?
                """, priority.name(), ticketId);
        if (changed == 0) {
            throw new ApplicationException("Ticket não encontrado", 404);
        }
        return findById(ticketId).orElseThrow(() -> new ApplicationException("Ticket não encontrado", 404));
    }

    @Override
    public boolean isParticipant(String ticketId, String userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM "ticket_participants" WHERE "ticketId" = ? AND "userId" = ?)
                """, Boolean.class, ticketId, userId));
    }

    @Override
    public List<String> findStaffUserIds(String ticketId) {
        return jdbc.queryForList("""
                SELECT DISTINCT u."id"
                FROM "users" u
                JOIN "tickets" t ON t."id" = ?
                WHERE u."active" = true
                  AND (
                    u."role" = CAST('ADMIN' AS "Role")
                    OR u."id" = t."agentId"
                    OR EXISTS (
                        SELECT 1 FROM "ticket_participants" p
                        WHERE p."ticketId" = t."id" AND p."userId" = u."id"
                    )
                    OR (
                        t."status" = CAST('WAITING' AS "TicketStatus")
                        AND t."agentId" IS NULL
                        AND (
                            u."id" = t."requestedAgentId"
                            OR (
                                t."requestedAgentId" IS NULL
                                AND u."role" = CAST('AGENT' AS "Role")
                                AND u."sectorId" = t."sectorId"
                            )
                        )
                    )
                  )
                """, String.class, ticketId);
    }

    private List<TicketView> buildViews(List<TicketRow> rows, boolean includeTags, boolean includeMessageCount) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<String> ids = rows.stream().map(row -> row.ticket().id()).toList();
        Map<String, List<Participant>> participants = loadParticipants(ids);
        Map<String, List<TagRef>> tags = includeTags ? loadTags(ids) : Map.of();
        return rows.stream().map(row -> new TicketView(
                row.ticket(),
                row.sector(),
                row.client(),
                row.agent(),
                row.requestedAgent(),
                participants.getOrDefault(row.ticket().id(), List.of()),
                includeTags ? tags.getOrDefault(row.ticket().id(), List.of()) : null,
                includeMessageCount ? row.messageCount() : null
        )).toList();
    }

    private Map<String, List<Participant>> loadParticipants(List<String> ticketIds) {
        String placeholders = String.join(",", java.util.Collections.nCopies(ticketIds.size(), "?"));
        List<ParticipantRow> rows = jdbc.query("""
                SELECT p."id", p."ticketId", p."userId", p."addedById", p."createdAt",
                       u."id" AS "user_id", u."name" AS "user_name", u."email" AS "user_email",
                       u."role"::text AS "user_role",
                       added."id" AS "added_id", added."name" AS "added_name"
                FROM "ticket_participants" p
                JOIN "users" u ON u."id" = p."userId"
                LEFT JOIN "users" added ON added."id" = p."addedById"
                WHERE p."ticketId" IN (""" + placeholders + ") ORDER BY p.\"createdAt\" ASC",
                (result, row) -> new ParticipantRow(
                        result.getString("ticketId"),
                        new Participant(result.getString("id"), result.getString("ticketId"),
                                result.getString("userId"), result.getString("addedById"),
                                instant(result.getTimestamp("createdAt")),
                                new UserRef(result.getString("user_id"), result.getString("user_name"),
                                        result.getString("user_email"), null, null, result.getString("user_role"), null),
                                result.getString("added_id") == null ? null
                                        : new UserRef(result.getString("added_id"), result.getString("added_name"),
                                        null, null, null, null, null))
                ),
                ticketIds.toArray()
        );
        Map<String, List<Participant>> result = new HashMap<>();
        for (ParticipantRow row : rows) {
            result.computeIfAbsent(row.ticketId(), ignored -> new ArrayList<>()).add(row.participant());
        }
        return result;
    }

    private Map<String, List<TagRef>> loadTags(List<String> ticketIds) {
        String placeholders = String.join(",", java.util.Collections.nCopies(ticketIds.size(), "?"));
        List<TagRow> rows = jdbc.query("""
                SELECT relation."B" AS "ticket_id", tag."id", tag."name"
                FROM "_TagToTicket" relation
                JOIN "tags" tag ON tag."id" = relation."A"
                WHERE relation."B" IN (""" + placeholders + ") ORDER BY tag.\"name\" ASC",
                (result, row) -> new TagRow(result.getString("ticket_id"),
                        new TagRef(result.getString("id"), result.getString("name"))),
                ticketIds.toArray()
        );
        Map<String, List<TagRef>> result = new HashMap<>();
        for (TagRow row : rows) {
            result.computeIfAbsent(row.ticketId(), ignored -> new ArrayList<>()).add(row.tag());
        }
        return result;
    }

    private Map<String, String> loadLastMessages(List<String> ticketIds) {
        String placeholders = String.join(",", java.util.Collections.nCopies(ticketIds.size(), "?"));
        List<Object[]> rows = jdbc.query("""
                SELECT DISTINCT ON (m."ticketId") m."ticketId", m."content"
                FROM "messages" m
                WHERE m."ticketId" IN (""" + placeholders + """
                )
                ORDER BY m."ticketId", m."createdAt" DESC
                """, (result, row) -> new Object[]{result.getString("ticketId"), result.getString("content")},
                ticketIds.toArray());
        Map<String, String> result = new HashMap<>();
        for (Object[] row : rows) {
            result.put((String) row[0], (String) row[1]);
        }
        return result;
    }

    private Ticket mapTicket(ResultSet result) throws SQLException {
        return new Ticket(
                result.getString("id"),
                result.getString("subject"),
                TicketStatus.valueOf(result.getString("status")),
                TicketPriority.valueOf(result.getString("priority")),
                TicketChannel.valueOf(result.getString("channel")),
                result.getString("sectorId"),
                result.getString("clientId"),
                result.getString("requestedAgentId"),
                result.getBoolean("requestedAnyAgent"),
                result.getString("agentId"),
                instant(result.getTimestamp("createdAt")),
                instant(result.getTimestamp("updatedAt")),
                instant(result.getTimestamp("closedAt"))
        );
    }

    private TicketRow mapRow(ResultSet result) throws SQLException {
        Ticket ticket = new Ticket(
                result.getString("ticket_id"),
                result.getString("subject"),
                TicketStatus.valueOf(result.getString("ticket_status")),
                TicketPriority.valueOf(result.getString("ticket_priority")),
                TicketChannel.valueOf(result.getString("ticket_channel")),
                result.getString("ticket_sector_id"),
                result.getString("ticket_client_id"),
                result.getString("ticket_requested_agent_id"),
                result.getBoolean("requestedAnyAgent"),
                result.getString("ticket_agent_id"),
                instant(result.getTimestamp("ticket_created_at")),
                instant(result.getTimestamp("ticket_updated_at")),
                instant(result.getTimestamp("ticket_closed_at"))
        );
        return new TicketRow(
                ticket,
                new SectorRef(result.getString("sector_id"), result.getString("sector_name"),
                        result.getString("sector_slug")),
                new UserRef(result.getString("client_id"), result.getString("client_name"),
                        result.getString("client_email"), result.getString("client_company"),
                        result.getString("client_phone"), result.getString("client_role"),
                        result.getString("client_picture")),
                userRef(result, "agent_id", "agent_name", "agent_email", "agent_role", "agent_picture"),
                userRef(result, "requested_id", "requested_name", "requested_email", "requested_role",
                        "requested_picture"),
                result.getLong("message_count")
        );
    }

    private UserRef userRef(ResultSet result, String id, String name, String email,
                            String role, String picture) throws SQLException {
        String userId = result.getString(id);
        return userId == null ? null : new UserRef(userId, result.getString(name), result.getString(email),
                null, null, result.getString(role), result.getString(picture));
    }

    private Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    private record TicketRow(Ticket ticket, SectorRef sector, UserRef client, UserRef agent,
                             UserRef requestedAgent, long messageCount) {
    }

    private record ParticipantRow(String ticketId, Participant participant) {
    }

    private record TagRow(String ticketId, TagRef tag) {
    }
}
