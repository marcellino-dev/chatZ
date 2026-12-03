package com.chatz.domain.message;

public record MessageAttachment(
        String url,
        String filename,
        String originalName,
        String mimetype,
        double size,
        String type,
        Boolean sticker
) {
}
