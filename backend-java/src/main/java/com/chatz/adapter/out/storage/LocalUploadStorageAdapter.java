package com.chatz.adapter.out.storage;

import com.chatz.application.ApplicationException;
import com.chatz.application.upload.UploadStoragePort;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

@Component
public class LocalUploadStorageAdapter implements UploadStoragePort {
    private final Path uploadsDirectory;

    public LocalUploadStorageAdapter(Path uploadsDirectory) {
        this.uploadsDirectory = uploadsDirectory;
    }

    @Override
    public String save(String originalName, byte[] content) {
        String filename = UUID.randomUUID() + extension(originalName);
        Path destination = uploadsDirectory.resolve(filename).normalize();
        if (!destination.startsWith(uploadsDirectory)) {
            throw new ApplicationException("Nome de arquivo inválido", 400);
        }
        try {
            Files.write(destination, content);
            return filename;
        } catch (IOException exception) {
            throw new ApplicationException("Não foi possível salvar o arquivo", 500);
        }
    }

    @Override
    public String copy(String filename) {
        Path source = resolve(filename);
        try {
            String copiedFilename = UUID.randomUUID() + extension(filename);
            Path destination = resolve(copiedFilename);
            Files.copy(source, destination);
            return copiedFilename;
        } catch (IOException exception) {
            throw new ApplicationException("Não foi possível copiar o arquivo", 500, exception);
        }
    }

    @Override
    public void delete(String filename) {
        Path source = resolve(filename);
        try {
            Files.deleteIfExists(source);
        } catch (IOException exception) {
            throw new ApplicationException("Não foi possível excluir o arquivo", 500, exception);
        }
    }

    private Path resolve(String filename) {
        if (filename == null || !filename.equals(Path.of(filename).getFileName().toString())) {
            throw new ApplicationException("Nome de arquivo inválido", 400);
        }
        Path source = uploadsDirectory.resolve(filename).normalize();
        if (!source.startsWith(uploadsDirectory)) {
            throw new ApplicationException("Nome de arquivo inválido", 400);
        }
        return source;
    }

    private String extension(String originalName) {
        String basename = originalName == null ? "" : originalName.replace('\\', '/');
        basename = basename.substring(basename.lastIndexOf('/') + 1);
        int dot = basename.lastIndexOf('.');
        if (dot <= 0) {
            return "";
        }
        String extension = basename.substring(dot);
        return extension.matches("\\.[A-Za-z0-9]{1,15}") ? extension : "";
    }
}
