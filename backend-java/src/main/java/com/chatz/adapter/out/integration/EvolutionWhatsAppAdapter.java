package com.chatz.adapter.out.integration;

import com.chatz.application.message.DeliveryException;
import com.chatz.application.message.WhatsAppDeliveryPort;
import com.chatz.application.bot.WhatsAppTextPort;
import com.chatz.application.bot.WhatsAppIncomingMediaPort;
import com.chatz.application.upload.UploadStoragePort;
import com.chatz.application.whatsapp.WhatsAppProfilePort;
import com.chatz.domain.message.MessageAttachment;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@Component
public class EvolutionWhatsAppAdapter implements WhatsAppDeliveryPort, WhatsAppTextPort,
        WhatsAppIncomingMediaPort, WhatsAppProfilePort {
    private final HttpClient http;
    private final ObjectMapper objectMapper;
    private final String apiUrl;
    private final String apiKey;
    private final String instance;
    private final String baseUrl;
    private final Path uploadsDirectory;
    private final UploadStoragePort uploadStorage;

    public EvolutionWhatsAppAdapter(
            ObjectMapper objectMapper,
            @Value("${chatz.whatsapp.api-url}") String apiUrl,
            @Value("${chatz.whatsapp.api-key}") String apiKey,
            @Value("${chatz.whatsapp.instance}") String instance,
            @Value("${chatz.whatsapp.base-url}") String baseUrl,
            @Value("${chatz.uploads-dir}") String uploadsDirectory,
            UploadStoragePort uploadStorage
    ) {
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        this.objectMapper = objectMapper;
        this.apiUrl = trimTrailingSlash(apiUrl);
        this.apiKey = apiKey;
        this.instance = URLEncoder.encode(instance, StandardCharsets.UTF_8);
        this.baseUrl = trimTrailingSlash(baseUrl);
        this.uploadsDirectory = Path.of(uploadsDirectory).toAbsolutePath().normalize();
        this.uploadStorage = uploadStorage;
    }

    @Override
    public void deliver(String phone, String senderName, String content, MessageAttachment attachment) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new DeliveryException("Evolution API key is not configured");
        }
        String number = normalizePhone(phone);
        if (attachment == null) {
            if (!content.trim().isEmpty()) {
                sendJson("message/sendText", Map.of(
                        "number", number,
                        "text", format(senderName, content)
                ));
            }
            return;
        }

        String mediaType = detectMediaType(attachment.mimetype());
        byte[] stickerBytes = null;
        if (Boolean.TRUE.equals(attachment.sticker())) {
            stickerBytes = readSticker(attachment);
        }
        if ("audio".equals(mediaType) && !content.trim().isEmpty()) {
            sendJson("message/sendText", Map.of(
                    "number", number,
                    "text", format(senderName, content.trim())
            ));
        }
        if ("audio".equals(mediaType) && content.trim().isEmpty()) {
            sendJson("message/sendText", Map.of(
                    "number", number,
                    "text", format(senderName, "Enviou um áudio")
            ));
        }

        if (stickerBytes != null) {
            String mimetype = attachment.mimetype().split(";", 2)[0].trim().toLowerCase();
            sendJson("message/sendSticker", Map.of(
                    "number", number,
                    "sticker", Base64.getEncoder().encodeToString(stickerBytes),
                    "notConvertSticker", "image/webp".equals(mimetype)
            ));
            return;
        }

        String url = baseUrl + attachment.url();
        String filename = Path.of(attachment.originalName().replace('\\', '/')).getFileName().toString();
        if ("audio".equals(mediaType)) {
            sendJson("message/sendWhatsAppAudio", Map.of("number", number, "audio", url));
            return;
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("number", number);
        body.put("mediatype", mediaType);
        body.put("mimetype", attachment.mimetype());
        body.put("media", url);
        body.put("fileName", filename);
        body.put("caption", format(senderName, content.trim()));
        sendJson("message/sendMedia", body);
    }

    @Override
    public void sendText(String phone, String text) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new DeliveryException("Evolution API key is not configured");
        }
        sendJson("message/sendText", Map.of("number", normalizePhone(phone), "text", text));
    }

    @Override
    public Optional<MessageAttachment> download(String messageType, Map<String, Object> messageData) {
        if (!java.util.Set.of("imageMessage", "videoMessage", "audioMessage", "documentMessage", "stickerMessage")
                .contains(messageType)) {
            return Optional.empty();
        }
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("key", messageData.get("key"));
        message.put("message", messageData.get("message"));
        message.put("messageType", messageType);
        message.put("messageTimestamp", messageData.get("messageTimestamp"));
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(apiUrl + "/chat/getBase64FromMediaMessage/" + instance))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .header("apikey", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(json(Map.of("message", message, "convertToMp4", false)),
                        StandardCharsets.UTF_8))
                .build();
        try {
            HttpResponse<String> response = http.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return Optional.empty();
            }
            JsonNode result = objectMapper.readTree(response.body());
            if (result == null || !result.path("base64").isTextual() || result.path("base64").asText().isBlank()) {
                return Optional.empty();
            }
            String mimetype = result.path("mimetype").asText(defaultMimetype(messageType));
            byte[] content;
            try {
                content = Base64.getDecoder().decode(result.path("base64").asText());
            } catch (IllegalArgumentException exception) {
                return Optional.empty();
            }
            String originalName = originalName(messageData, messageType);
            String filename = uploadStorage.save(originalName, content);
            String type = detectMediaType(mimetype);
            return Optional.of(new MessageAttachment("/uploads/" + filename, filename, originalName,
                    mimetype, content.length, type, "stickerMessage".equals(messageType)));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new DeliveryException("Evolution media download was interrupted", exception);
        } catch (IOException exception) {
            throw new DeliveryException("Evolution media download failed", exception);
        }
    }

    @Override
    public java.util.Optional<String> fetchProfilePictureUrl(String phone) {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(apiUrl + "/chat/fetchProfilePictureUrl/" + instance))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .header("apikey", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(json(Map.of("number", normalizePhone(phone))),
                        StandardCharsets.UTF_8))
                .build();
        try {
            HttpResponse<String> response = http.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new DeliveryException("Evolution API returned HTTP " + response.statusCode());
            }
            JsonNode result = objectMapper.readTree(response.body());
            String picture = result == null ? "" : result.path("profilePictureUrl").asText("");
            java.net.URI uri = java.net.URI.create(picture);
            if (("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null) {
                return java.util.Optional.of(picture);
            }
            return java.util.Optional.empty();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new DeliveryException("Evolution profile picture request was interrupted", exception);
        } catch (IOException | IllegalArgumentException exception) {
            throw new DeliveryException("Evolution profile picture request failed", exception);
        }
    }

    private void sendJson(String endpoint, Map<String, Object> body) {
        String json = json(body);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(apiUrl + "/" + endpoint + "/" + instance))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .header("apikey", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();
        try {
            HttpResponse<Void> response = http.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new DeliveryException("Evolution API returned HTTP " + response.statusCode());
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new DeliveryException("Evolution API request was interrupted", exception);
        } catch (IOException exception) {
            throw new DeliveryException("Evolution API request failed", exception);
        }
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new DeliveryException("Could not encode Evolution API request", exception);
        }
    }

    private String originalName(Map<String, Object> data, String messageType) {
        JsonNode message = objectMapper.valueToTree(data.get("message"));
        String filename = message.path("documentMessage").path("fileName").asText("");
        if (!filename.isBlank()) {
            return Path.of(filename.replace('\\', '/')).getFileName().toString();
        }
        return switch (messageType) {
            case "imageMessage" -> "imagem.jpg";
            case "videoMessage" -> "video.mp4";
            case "audioMessage" -> "audio.ogg";
            case "stickerMessage" -> "figurinha.webp";
            default -> "arquivo";
        };
    }

    private String defaultMimetype(String messageType) {
        return switch (messageType) {
            case "imageMessage" -> "image/jpeg";
            case "videoMessage" -> "video/mp4";
            case "audioMessage" -> "audio/ogg";
            case "stickerMessage" -> "image/webp";
            default -> "application/octet-stream";
        };
    }

    private byte[] readSticker(MessageAttachment attachment) {
        String filename = attachment.filename();
        if (!filename.matches("[a-zA-Z0-9._-]+") || !attachment.url().equals("/uploads/" + filename)) {
            throw new DeliveryException("Sticker file reference is invalid");
        }
        Path file = uploadsDirectory.resolve(filename).normalize();
        if (!file.startsWith(uploadsDirectory)) {
            throw new DeliveryException("Sticker file reference is invalid");
        }
        try {
            return Files.readAllBytes(file);
        } catch (IOException exception) {
            throw new DeliveryException("Sticker file is unavailable", exception);
        }
    }

    private String normalizePhone(String phone) {
        String digits = phone.replaceAll("\\D", "");
        return digits.length() == 11 && !digits.startsWith("55") ? "55" + digits : digits;
    }

    private String detectMediaType(String mimetype) {
        if (mimetype.startsWith("image/")) {
            return "image";
        }
        if (mimetype.startsWith("video/")) {
            return "video";
        }
        if (mimetype.startsWith("audio/")) {
            return "audio";
        }
        return "document";
    }

    private String format(String senderName, String text) {
        return text.isEmpty() ? "*" + senderName + ":*" : "*" + senderName + ":*\n" + text;
    }

    private static String trimTrailingSlash(String value) {
        if (value == null) {
            return "";
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
