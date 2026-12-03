package com.chatz.adapter.out.persistence;

import com.chatz.application.ApplicationException;
import com.chatz.domain.contact.Contact;
import com.chatz.domain.contact.ContactRepository;
import com.chatz.domain.contact.ContactRepository.Changes;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcContactRepository implements ContactRepository {
    private static final String NORMALIZED_CLIENT_PHONE = """
            CASE
              WHEN length(regexp_replace(u."phone", '[^0-9]', '', 'g')) IN (10, 11)
                THEN '55' || regexp_replace(u."phone", '[^0-9]', '', 'g')
              WHEN length(regexp_replace(u."phone", '[^0-9]', '', 'g')) IN (12, 13)
                   AND substring(regexp_replace(u."phone", '[^0-9]', '', 'g'), 1, 2) = '55'
                THEN regexp_replace(u."phone", '[^0-9]', '', 'g')
              ELSE NULL
            END
            """;
    private static final String CONTACT_COLUMNS = """
            c."id", c."name", c."phone", c."normalizedPhone", c."company", c."createdAt", c."updatedAt"
            """;
    private final JdbcTemplate jdbc;

    public JdbcContactRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Contact> findAll(String query) {
        StringBuilder sql = new StringBuilder("""
                WITH client_users AS (
                    SELECT u."id", u."email",
                           CASE
                             WHEN length(regexp_replace(u."phone", '[^0-9]', '', 'g')) IN (10, 11)
                               THEN '55' || regexp_replace(u."phone", '[^0-9]', '', 'g')
                             WHEN length(regexp_replace(u."phone", '[^0-9]', '', 'g')) IN (12, 13)
                                  AND substring(regexp_replace(u."phone", '[^0-9]', '', 'g'), 1, 2) = '55'
                               THEN regexp_replace(u."phone", '[^0-9]', '', 'g')
                             ELSE NULL
                           END AS "normalizedPhone"
                    FROM "users" u
                    WHERE u."role" = 'CLIENT' AND u."phone" IS NOT NULL
                ),
                ticket_summary AS (
                    SELECT cu."normalizedPhone", COUNT(t."id") AS "conversationsCount",
                           MAX(COALESCE(last_message."createdAt", t."createdAt")) AS "lastInteractionAt"
                    FROM client_users cu
                    JOIN "tickets" t ON t."clientId" = cu."id"
                    LEFT JOIN LATERAL (
                        SELECT m."createdAt" FROM "messages" m
                        WHERE m."ticketId" = t."id"
                        ORDER BY m."createdAt" DESC LIMIT 1
                    ) last_message ON TRUE
                    WHERE cu."normalizedPhone" IS NOT NULL
                    GROUP BY cu."normalizedPhone"
                ),
                client_email AS (
                    SELECT DISTINCT ON ("normalizedPhone") "normalizedPhone", "email"
                    FROM client_users
                    WHERE "normalizedPhone" IS NOT NULL AND "email" IS NOT NULL
                    ORDER BY "normalizedPhone", "id"
                )
                SELECT
                """ + CONTACT_COLUMNS + """
                       , ce."email", COALESCE(ts."conversationsCount", 0) AS "conversationsCount",
                       ts."lastInteractionAt", tag."id" AS "tag_id", tag."name" AS "tag_name"
                FROM "contacts" c
                LEFT JOIN client_email ce ON ce."normalizedPhone" = c."normalizedPhone"
                LEFT JOIN ticket_summary ts ON ts."normalizedPhone" = c."normalizedPhone"
                LEFT JOIN "_ContactToTag" relation ON relation."A" = c."id"
                LEFT JOIN "tags" tag ON tag."id" = relation."B"
                WHERE 1=1
                """);
        List<Object> parameters = new ArrayList<>();
        if (query != null) {
            String normalizedQuery = query.replaceAll("\\D", "");
            sql.append("""
                     AND (POSITION(? IN c."name") > 0
                       OR POSITION(? IN COALESCE(c."company", '')) > 0
                    """);
            parameters.add(query);
            parameters.add(query);
            if (!normalizedQuery.isEmpty()) {
                sql.append(" OR POSITION(? IN c.\"normalizedPhone\") > 0");
                parameters.add(normalizedQuery);
            }
            sql.append(")");
        }
        sql.append(" ORDER BY c.\"name\" ASC, tag.\"name\" ASC");
        return queryContacts(sql.toString(), parameters.toArray());
    }

    @Override
    public Optional<Contact> findById(String id) {
        return queryContacts("SELECT " + CONTACT_COLUMNS
                + ", NULL::text AS \"email\", NULL::bigint AS \"conversationsCount\", NULL::timestamp AS \"lastInteractionAt\", "
                + "tag.\"id\" AS \"tag_id\", tag.\"name\" AS \"tag_name\" "
                + "FROM \"contacts\" c LEFT JOIN \"_ContactToTag\" relation ON relation.\"A\" = c.\"id\" "
                + "LEFT JOIN \"tags\" tag ON tag.\"id\" = relation.\"B\" WHERE c.\"id\" = ?",
                id).stream().findFirst();
    }

    @Override
    public Optional<Contact> findByNormalizedPhone(String normalizedPhone) {
        return queryContacts("SELECT " + CONTACT_COLUMNS
                + ", NULL::text AS \"email\", NULL::bigint AS \"conversationsCount\", NULL::timestamp AS \"lastInteractionAt\", "
                + "tag.\"id\" AS \"tag_id\", tag.\"name\" AS \"tag_name\" "
                + "FROM \"contacts\" c LEFT JOIN \"_ContactToTag\" relation ON relation.\"A\" = c.\"id\" "
                + "LEFT JOIN \"tags\" tag ON tag.\"id\" = relation.\"B\" WHERE c.\"normalizedPhone\" = ?",
                normalizedPhone).stream().findFirst();
    }

    @Override
    public Contact create(String name, String phone, String normalizedPhone, String company) {
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO "contacts" ("id", "name", "phone", "normalizedPhone", "company", "updatedAt")
                VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                """, id, name, phone, normalizedPhone, company);
        return findById(id).orElseThrow(() -> new ApplicationException("Contato não encontrado", 404));
    }

    @Override
    public Contact update(String id, Changes changes) {
        List<String> assignments = new ArrayList<>();
        List<Object> values = new ArrayList<>();
        if (changes.nameProvided()) {
            assignments.add("\"name\" = ?");
            values.add(changes.name());
        }
        if (changes.phoneProvided()) {
            assignments.add("\"phone\" = ?");
            values.add(changes.phone());
            assignments.add("\"normalizedPhone\" = ?");
            values.add(changes.normalizedPhone());
        }
        if (changes.companyProvided()) {
            assignments.add("\"company\" = ?");
            values.add(changes.company());
        }
        assignments.add("\"updatedAt\" = CURRENT_TIMESTAMP");
        values.add(id);
        if (jdbc.update("UPDATE \"contacts\" SET " + String.join(", ", assignments) + " WHERE \"id\" = ?",
                values.toArray()) == 0) {
            throw new ApplicationException("Contato não encontrado", 404);
        }
        return findById(id).orElseThrow(() -> new ApplicationException("Contato não encontrado", 404));
    }

    @Override
    public void delete(String id) {
        if (jdbc.update("DELETE FROM \"contacts\" WHERE \"id\" = ?", id) == 0) {
            throw new ApplicationException("Contato não encontrado", 404);
        }
    }

    @Override
    public boolean tagExists(String tagId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM \"tags\" WHERE \"id\" = ?)", Boolean.class, tagId));
    }

    @Override
    public Contact addTag(String contactId, String tagId) {
        jdbc.update("""
                INSERT INTO "_ContactToTag" ("A", "B") VALUES (?, ?)
                ON CONFLICT ("A", "B") DO NOTHING
                """, contactId, tagId);
        return findById(contactId).orElseThrow(() -> new ApplicationException("Contato não encontrado", 404));
    }

    @Override
    public Contact removeTag(String contactId, String tagId) {
        jdbc.update("DELETE FROM \"_ContactToTag\" WHERE \"A\" = ? AND \"B\" = ?", contactId, tagId);
        return findById(contactId).orElseThrow(() -> new ApplicationException("Contato não encontrado", 404));
    }

    @Override
    public void syncIdentity(Contact contact, String previousNormalizedPhone) {
        if (previousNormalizedPhone != null && !previousNormalizedPhone.equals(contact.normalizedPhone())) {
            resetIdentity(previousNormalizedPhone);
        }
        jdbc.update("""
                UPDATE "users" u SET "name" = ?, "company" = ?, "updatedAt" = CURRENT_TIMESTAMP
                WHERE u."role" = 'CLIENT' AND
                """ + NORMALIZED_CLIENT_PHONE + """
                  = ? AND (u."name" IS DISTINCT FROM ? OR u."company" IS DISTINCT FROM ?)
                """, contact.name(), contact.company(), contact.normalizedPhone(),
                contact.name(), contact.company());
    }

    @Override
    public void resetIdentity(String normalizedPhone) {
        jdbc.update("""
                UPDATE "users" u
                SET "name" = 'Cliente ' || RIGHT(regexp_replace(u."phone", '[^0-9]', '', 'g'), 4),
                    "company" = NULL, "updatedAt" = CURRENT_TIMESTAMP
                WHERE u."role" = 'CLIENT' AND """ + NORMALIZED_CLIENT_PHONE + " = ?",
                normalizedPhone);
    }

    @Override
    public Optional<ContactUser> findUserByNormalizedPhone(String normalizedPhone) {
        return jdbc.query("""
                SELECT u."id", u."role"::text AS "role"
                FROM "users" u
                WHERE
                """ + NORMALIZED_CLIENT_PHONE + """
                  = ?
                ORDER BY u."createdAt" ASC LIMIT 1
                """, (result, row) -> new ContactUser(result.getString("id"), result.getString("role")),
                normalizedPhone).stream().findFirst();
    }

    @Override
    public Optional<ContactUser> findClientByNormalizedPhone(String normalizedPhone) {
        return jdbc.query("""
                SELECT u."id", u."role"::text AS "role"
                FROM "users" u
                WHERE u."role" = 'CLIENT' AND
                """ + NORMALIZED_CLIENT_PHONE + """
                  = ?
                ORDER BY u."createdAt" ASC LIMIT 1
                """, (result, row) -> new ContactUser(result.getString("id"), result.getString("role")),
                normalizedPhone).stream().findFirst();
    }

    @Override
    public ContactUser createClient(String name, String normalizedPhone, String company) {
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO "users" ("id", "name", "phone", "company", "role", "updatedAt")
                VALUES (?, ?, ?, ?, CAST(? AS "Role"), CURRENT_TIMESTAMP)
                """, id, name, normalizedPhone, company, "CLIENT");
        return new ContactUser(id, "CLIENT");
    }

    private List<Contact> queryContacts(String sql, Object... parameters) {
        List<ContactRow> rows = jdbc.query(sql, (result, row) -> new ContactRow(mapContact(result),
                result.getString("tag_id"), result.getString("tag_name")), parameters);
        Map<String, ContactBuilder> grouped = new LinkedHashMap<>();
        for (ContactRow row : rows) {
            Contact contact = row.contact();
            ContactBuilder builder = grouped.computeIfAbsent(contact.id(), ignored -> new ContactBuilder(contact));
            if (row.tagId() != null) {
                builder.tags.add(new Contact.TagRef(row.tagId(), row.tagName()));
            }
        }
        return grouped.values().stream().map(ContactBuilder::build).toList();
    }

    private Contact mapContact(ResultSet result) throws SQLException {
        Timestamp createdAt = result.getTimestamp("createdAt");
        Timestamp updatedAt = result.getTimestamp("updatedAt");
        Timestamp lastInteractionAt = result.getTimestamp("lastInteractionAt");
        return new Contact(result.getString("id"), result.getString("name"), result.getString("phone"),
                result.getString("normalizedPhone"), result.getString("company"),
                createdAt == null ? null : createdAt.toInstant(), updatedAt == null ? null : updatedAt.toInstant(),
                List.of(), result.getString("email"),
                result.getObject("conversationsCount") == null ? null : result.getLong("conversationsCount"),
                lastInteractionAt == null ? null : lastInteractionAt.toInstant());
    }

    private record ContactRow(Contact contact, String tagId, String tagName) {
    }

    private static final class ContactBuilder {
        private final Contact contact;
        private final List<Contact.TagRef> tags = new ArrayList<>();

        private ContactBuilder(Contact contact) {
            this.contact = contact;
        }

        private Contact build() {
            return new Contact(contact.id(), contact.name(), contact.phone(), contact.normalizedPhone(),
                    contact.company(), contact.createdAt(), contact.updatedAt(), List.copyOf(tags),
                    contact.email(), contact.conversationsCount(), contact.lastInteractionAt());
        }
    }
}
