package com.chatz.application.upload;

import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
public class UploadService {
    private final UploadStoragePort storage;

    public UploadService(UploadStoragePort storage) {
        this.storage = storage;
    }

    public UploadedFile upload(String originalName, String mimetype, byte[] content) {
        String filename = storage.save(originalName, content);
        String type = mediaType(mimetype);
        return new UploadedFile("/uploads/" + filename, filename, originalName, mimetype, content.length, type);
    }

    public UploadedFile copy(String filename, String originalName, String mimetype, long size) {
        String copiedFilename = storage.copy(filename);
        String type = mediaType(mimetype);
        return new UploadedFile("/uploads/" + copiedFilename, copiedFilename, originalName,
                mimetype, size, type);
    }

    public void delete(String filename) {
        storage.delete(filename);
    }

    private String mediaType(String mimetype) {
        String value = mimetype == null ? "" : mimetype.toLowerCase(Locale.ROOT);
        if (value.startsWith("image/")) {
            return "image";
        }
        if (value.startsWith("video/")) {
            return "video";
        }
        if (value.startsWith("audio/")) {
            return "audio";
        }
        return "document";
    }

    public record UploadedFile(
            String url,
            String filename,
            String originalName,
            String mimetype,
            long size,
            String type
    ) {
    }
}
