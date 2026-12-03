package com.chatz.application.upload;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UploadServiceTest {
    @Test
    void mapsUploadedFileMetadataAndDetectsMediaType() {
        UploadStoragePort storage = mock(UploadStoragePort.class);
        when(storage.save("photo.png", new byte[]{1, 2})).thenReturn("stored-id.png");

        UploadService.UploadedFile result = new UploadService(storage)
                .upload("photo.png", "image/png", new byte[]{1, 2});

        assertEquals("/uploads/stored-id.png", result.url());
        assertEquals("stored-id.png", result.filename());
        assertEquals(2, result.size());
        assertEquals("image", result.type());
    }

    @Test
    void unknownMimeTypeIsReturnedAsDocument() {
        UploadStoragePort storage = mock(UploadStoragePort.class);
        when(storage.save("archive", new byte[0])).thenReturn("stored-id");

        UploadService.UploadedFile result = new UploadService(storage)
                .upload("archive", "application/zip", new byte[0]);

        assertEquals("document", result.type());
    }
}
