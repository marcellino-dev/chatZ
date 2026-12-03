package com.chatz.adapter.out.persistence;

import com.chatz.domain.ticket.TicketCollaborationRepository;
import com.chatz.domain.ticket.TicketNote;
import com.chatz.domain.ticket.TicketView.Participant;
import com.chatz.domain.ticket.TicketView.TagRef;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcTicketCollaborationRepository implements TicketCollaborationRepository {
    private final JdbcTemplate jdbc;

    public JdbcTicketCollaborationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ParticipantUser> findParticipantUser(String userId) {
        List<ParticipantUser> users = jdbc.query("""
                SELECT "id", "name", "email", "role"::text AS "role", "active"
                FROM "users" WHERE "id" = ?
                """, (result, row) -> new ParticipantUser(result.getString("id"), result.getString("name"),
                result.getString("email"), result.getString("role"), result.getBoolean("active")), userId);
        return users.stream().findFirst();
    }

    @Override
    public Optional<Participant> findParticipant(String ticketId, String userId) {
        List<Participant> participants = jdbc.query(participantSelect() +
                        " WHERE p.\"ticketId\" = ? AND p.\"userId\" = ?",
                (result, row) -> mapParticipant(result), ticketId, userId);
        return participants.stream().findFirst();
    }

    @Override
    public List<Participant> findParticipants(String ticketId) {
        return jdbc.query(participantSelect() +
                        " WHERE p.\"ticketId\" = ? ORDER BY p.\"createdAt\" ASC",
                (result, row) -> mapParticipant(result), ticketId);
    }

    @Override
    public boolean addParticipant(String ticketId, String userId, String addedById) {
        return jdbc.update("""
                INSERT INTO "ticket_participants" ("id", "ticketId", "userId", "addedById")
                VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING
                """, UUID.randomUUID().toString(), ticketId, userId, addedById) > 0;
    }

    @Override
    public int removeParticipant(String ticketId, String userId) {
        return jdbc.update("""
                DELETE FROM "ticket_participants" WHERE "ticketId" = ? AND "userId" = ?
                """, ticketId, userId);
    }

    @Override
    public List<TicketNote> findNotes(String ticketId) {
        return jdbc.query(noteSelect() + " WHERE n.\"ticketId\" = ? ORDER BY n.\"createdAt\" ASC",
                (result, row) -> mapNote(result), ticketId);
    }

    @Override
    public Optional<TicketNote> findNote(String ticketId, String noteId) {
        List<TicketNote> notes = jdbc.query(noteSelect() +
                        " WHERE n.\"ticketId\" = ? AND n.\"id\" = ?",
                (result, row) -> mapNote(result), ticketId, noteId);
        return notes.stream().findFirst();
    }

    @Override
    public TicketNote createNote(String ticketId, String authorId, String content) {
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO "ticket_notes" ("id", "content", "ticketId", "authorId", "updatedAt")
                VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)
                """, id, content, ticketId, authorId);
        return findNote(ticketId, id).orElseThrow();
    }

    @Override
    public TicketNote updateNote(String ticketId, String noteId, String content) {
        int changed = jdbc.update("""
                UPDATE "ticket_notes" SET "content" = ?, "updatedAt" = CURRENT_TIMESTAMP
                WHERE "ticketId" = ? AND "id" = ?
                """, content, ticketId, noteId);
        if (changed == 0) {
            throw new IllegalStateException("Ticket note disappeared during update");
        }
        return findNote(ticketId, noteId).orElseThrow();
    }

    @Override
    public int deleteNote(String ticketId, String noteId) {
        return jdbc.update("""
                DELETE FROM "ticket_notes" WHERE "ticketId" = ? AND "id" = ?
                """, ticketId, noteId);
    }

    @Override
    public boolean tagExists(String tagId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM "tags" WHERE "id" = ?)
                """, Boolean.class, tagId));
    }

    @Override
    public List<TagRef> findTags(String ticketId) {
        return jdbc.query("""
                SELECT tag."id", tag."name"
                FROM "_TagToTicket" relation
                JOIN "tags" tag ON tag."id" = relation."A"
                WHERE relation."B" = ? ORDER BY tag."name" ASC
                """, (result, row) -> new TagRef(result.getString("id"), result.getString("name")), ticketId);
    }

    @Override
    public void addTag(String ticketId, String tagId) {
        jdbc.update("""
                INSERT INTO "_TagToTicket" ("A", "B") VALUES (?, ?) ON CONFLICT DO NOTHING
                """, tagId, ticketId);
    }

    @Override
    public void removeTag(String ticketId, String tagId) {
        jdbc.update("""
                DELETE FROM "_TagToTicket" WHERE "A" = ? AND "B" = ?
                """, tagId, ticketId);
    }

    private String participantSelect() {
        return """
                SELECT p."id", p."ticketId", p."userId", p."addedById", p."createdAt",
                       u."id" AS "user_id", u."name" AS "user_name", u."email" AS "user_email",
                       u."role"::text AS "user_role",
                       added."id" AS "added_id", added."name" AS "added_name"
                FROM "ticket_participants" p
                JOIN "users" u ON u."id" = p."userId"
                LEFT JOIN "users" added ON added."id" = p."addedById"
                """;
    }

    private String noteSelect() {
        return """
                SELECT n."id", n."content", n."ticketId", n."authorId", n."createdAt", n."updatedAt",
                       author."id" AS "author_id", author."name" AS "author_name",
                       author."role"::text AS "author_role"
                FROM "ticket_notes" n
                JOIN "users" author ON author."id" = n."authorId"
                """;
    }

    private Participant mapParticipant(ResultSet result) throws SQLException {
        return new Participant(result.getString("id"), result.getString("ticketId"),
                result.getString("userId"), result.getString("addedById"), instant(result.getTimestamp("createdAt")),
                new com.chatz.domain.ticket.TicketView.UserRef(result.getString("user_id"),
                        result.getString("user_name"), result.getString("user_email"),
                        null, null, result.getString("user_role"), null),
                result.getString("added_id") == null ? null
                        : new com.chatz.domain.ticket.TicketView.UserRef(result.getString("added_id"),
                        result.getString("added_name"), null, null, null, null, null));
    }

    private TicketNote mapNote(ResultSet result) throws SQLException {
        return new TicketNote(result.getString("id"), result.getString("content"), result.getString("ticketId"),
                result.getString("authorId"), instant(result.getTimestamp("createdAt")),
                instant(result.getTimestamp("updatedAt")),
                new TicketNote.Author(result.getString("author_id"), result.getString("author_name"),
                        result.getString("author_role")));
    }

    private java.time.Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }
}
