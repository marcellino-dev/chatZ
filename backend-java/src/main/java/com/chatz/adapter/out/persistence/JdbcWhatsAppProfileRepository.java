package com.chatz.adapter.out.persistence;

import com.chatz.application.whatsapp.WhatsAppProfileRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

@Repository
public class JdbcWhatsAppProfileRepository implements WhatsAppProfileRepository {
    private final JdbcTemplate jdbc;

    public JdbcWhatsAppProfileRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean refreshDue(String phone, Instant cutoff) {
        Boolean due = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM "users"
                    WHERE "role" = 'CLIENT'
                      AND regexp_replace(COALESCE("phone", ''), '\\D', '', 'g') = ?
                      AND ("profilePictureUpdatedAt" IS NULL OR "profilePictureUpdatedAt" < ?)
                )
                """, Boolean.class, digits(phone), Timestamp.from(cutoff));
        return Boolean.TRUE.equals(due);
    }

    @Override
    public List<ProfileTicket> updateClientsAndFindOpenTickets(String phone, String pictureUrl, Instant updatedAt) {
        String normalizedPhone = digits(phone);
        jdbc.update("""
                UPDATE "users" SET "profilePictureUrl" = COALESCE(?, "profilePictureUrl"),
                    "profilePictureUpdatedAt" = ?, "updatedAt" = CURRENT_TIMESTAMP
                WHERE "role" = 'CLIENT'
                  AND regexp_replace(COALESCE("phone", ''), '\\D', '', 'g') = ?
                """, pictureUrl, Timestamp.from(updatedAt), normalizedPhone);
        return jdbc.query("""
                SELECT t."id", t."sectorId" FROM "tickets" t
                JOIN "users" c ON c."id" = t."clientId"
                WHERE c."role" = 'CLIENT'
                  AND regexp_replace(COALESCE(c."phone", ''), '\\D', '', 'g') = ?
                  AND t."status" IN ('WAITING', 'IN_PROGRESS', 'TRANSFERRED')
                """, (result, row) -> new ProfileTicket(result.getString("id"), result.getString("sectorId")),
                normalizedPhone);
    }

    private String digits(String phone) {
        return phone.replaceAll("\\D", "");
    }
}
