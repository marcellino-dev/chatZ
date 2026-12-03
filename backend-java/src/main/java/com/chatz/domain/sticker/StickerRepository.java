package com.chatz.domain.sticker;

import java.util.List;
import java.util.Optional;

public interface StickerRepository {
    List<Sticker> findByUser(String userId);

    Optional<Sticker> findByUserAndSourceMessage(String userId, String messageId);

    Sticker create(String name, String url, String filename, String mimetype,
                   int size, String userId, String sourceMessageId);

    void delete(String id, String userId);
}
