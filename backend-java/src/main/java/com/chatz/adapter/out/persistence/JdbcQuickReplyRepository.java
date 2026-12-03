package com.chatz.adapter.out.persistence;

import com.chatz.application.ApplicationException;
import com.chatz.domain.quickreply.QuickReply;
import com.chatz.domain.quickreply.QuickReplyRepository;
import com.chatz.domain.quickreply.QuickReplyRepository.Changes;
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
public class JdbcQuickReplyRepository implements QuickReplyRepository {
    private static final String COLUMNS = """
            "id", "title", "content", "category", "createdAt", "updatedAt"
            """;

    private final JdbcTemplate jdbc;

    public JdbcQuickReplyRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<QuickReply> findAll() {
        return jdbc.query("SELECT " + COLUMNS + " FROM \"quick_replies\" ORDER BY \"title\" ASC",
                (result, row) -> map(result));
    }

    @Override
    public Optional<QuickReply> findById(String id) {
        List<QuickReply> replies = jdbc.query(
                "SELECT " + COLUMNS + " FROM \"quick_replies\" WHERE \"id\" = ?",
                (result, row) -> map(result),
                id
        );
        return replies.stream().findFirst();
    }

    @Override
    public QuickReply create(String title, String content, String category) {
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO "quick_replies" ("id", "title", "content", "category", "updatedAt")
                VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)
                """, id, title, content, category);
        return findById(id).orElseThrow(() -> new ApplicationException("Resposta pronta não encontrada", 404));
    }

    @Override
    public QuickReply update(String id, Changes changes) {
        List<String> assignments = new ArrayList<>();
        List<Object> values = new ArrayList<>();
        if (changes.titleProvided()) {
            assignments.add("\"title\" = ?");
            values.add(changes.title());
        }
        if (changes.contentProvided()) {
            assignments.add("\"content\" = ?");
            values.add(changes.content());
        }
        if (changes.categoryProvided()) {
            assignments.add("\"category\" = ?");
            values.add(changes.category());
        }
        assignments.add("\"updatedAt\" = CURRENT_TIMESTAMP");
        values.add(id);
        int changed = jdbc.update("UPDATE \"quick_replies\" SET " + String.join(", ", assignments) + " WHERE \"id\" = ?",
                values.toArray());
        if (changed == 0) {
            throw new ApplicationException("Resposta pronta não encontrada", 404);
        }
        return findById(id).orElseThrow(() -> new ApplicationException("Resposta pronta não encontrada", 404));
    }

    @Override
    public void delete(String id) {
        if (jdbc.update("DELETE FROM \"quick_replies\" WHERE \"id\" = ?", id) == 0) {
            throw new ApplicationException("Resposta pronta não encontrada", 404);
        }
    }

    private QuickReply map(ResultSet result) throws SQLException {
        Timestamp createdAt = result.getTimestamp("createdAt");
        Timestamp updatedAt = result.getTimestamp("updatedAt");
        return new QuickReply(
                result.getString("id"),
                result.getString("title"),
                result.getString("content"),
                result.getString("category"),
                createdAt == null ? null : createdAt.toInstant(),
                updatedAt == null ? null : updatedAt.toInstant()
        );
    }
}
