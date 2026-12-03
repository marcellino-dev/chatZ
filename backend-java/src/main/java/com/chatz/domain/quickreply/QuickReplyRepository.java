package com.chatz.domain.quickreply;

import java.util.List;
import java.util.Optional;

public interface QuickReplyRepository {
    List<QuickReply> findAll();

    Optional<QuickReply> findById(String id);

    QuickReply create(String title, String content, String category);

    QuickReply update(String id, Changes changes);

    void delete(String id);

    record Changes(
            boolean titleProvided, String title,
            boolean contentProvided, String content,
            boolean categoryProvided, String category
    ) {
    }
}
