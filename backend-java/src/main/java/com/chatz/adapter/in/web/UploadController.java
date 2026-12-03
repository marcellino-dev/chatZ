package com.chatz.adapter.in.web;

import com.chatz.application.ApplicationException;
import com.chatz.application.upload.UploadService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@RestController
@RequestMapping("/uploads")
public class UploadController {
    private final UploadService uploads;

    public UploadController(UploadService uploads) {
        this.uploads = uploads;
    }

    @PostMapping
    public ResponseEntity<UploadService.UploadedFile> upload(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ApplicationException("Nenhum arquivo enviado", 400);
        }
        try {
            return ResponseEntity.status(HttpStatus.CREATED).body(
                    uploads.upload(file.getOriginalFilename(), file.getContentType(), file.getBytes()));
        } catch (IOException exception) {
            throw new ApplicationException("Não foi possível ler o arquivo enviado", 400);
        }
    }
}
