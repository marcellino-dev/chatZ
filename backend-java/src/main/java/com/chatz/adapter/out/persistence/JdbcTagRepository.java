package com.chatz.adapter.out.persistence;

import com.chatz.domain.tag.Tag;
import com.chatz.domain.tag.TagRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class JdbcTagRepository implements TagRepository {
    private final JdbcTemplate jdbc;

    public JdbcTagRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Tag> findAll() {
        return jdbc.query("""
                SELECT "id", "name" FROM "tags" ORDER BY "name" ASC
                """, (result, row) -> new Tag(result.getString("id"), result.getString("name")));
    }
}
