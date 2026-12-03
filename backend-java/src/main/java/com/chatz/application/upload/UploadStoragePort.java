package com.chatz.application.upload;

public interface UploadStoragePort {
    String save(String originalName, byte[] content);

    String copy(String filename);

    void delete(String filename);
}
