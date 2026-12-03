package com.chatz.adapter.out.persistence;

import com.chatz.application.ApplicationException;
import com.chatz.domain.sticker.Sticker;
import com.chatz.domain.sticker.StickerRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcStickerRepository implements StickerRepository {
    private static final String COLUMNS = """
            "id", "name", "url", "filename", "mimetype", "size", "userId", "sourceMessageId", "createdAt"
            """;

    private final JdbcTemplate jdbc;

    public JdbcStickerRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Sticker> findByUser(String userId) {
        return jdbc.query("SELECT " + COLUMNS + " FROM \"stickers\" WHERE \"userId\" = ? ORDER BY \"createdAt\" DESC",
                (result, row) -> map(result), userId);
    }

    @Override
    public Optional<Sticker> findByUserAndSourceMessage(String userId, String messageId) {
        return jdbc.query("SELECT " + COLUMNS
                        + " FROM \"stickers\" WHERE \"userId\" = ? AND \"sourceMessageId\" = ?",
                (result, row) -> map(result), userId, messageId).stream().findFirst();
    }

    @Override
    public Sticker create(String name, String url, String filename, String mimetype,
                          int size, String userId, String sourceMessageId) {
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO "stickers" ("id", "name", "url", "filename", "mimetype", "size",
                    "userId", "sourceMessageId")
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, id, name, url, filename, mimetype, size, userId, sourceMessageId);
        return jdbc.query("SELECT " + COLUMNS + " FROM \"stickers\" WHERE \"id\" = ?",
                (result, row) -> map(result), id).stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("Sticker was not persisted"));
    }

    @Override
    public void delete(String id, String userId) {
        if (jdbc.update("DELETE FROM \"stickers\" WHERE \"id\" = ? AND \"userId\" = ?", id, userId) == 0) {
            throw new ApplicationException("Figurinha não encontrada", 404);
        }
    }

    private Sticker map(ResultSet result) throws SQLException {
        Timestamp createdAt = result.getTimestamp("createdAt");
        return new Sticker(result.getString("id"), result.getString("name"), result.getString("url"),
                result.getString("filename"), result.getString("mimetype"), result.getInt("size"),
                result.getString("userId"), result.getString("sourceMessageId"),
                createdAt == null ? null : createdAt.toInstant());
    }
}
