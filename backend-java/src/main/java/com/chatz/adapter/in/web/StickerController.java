package com.chatz.adapter.in.web;

import com.chatz.adapter.in.security.UserPrincipal;
import com.chatz.application.ApplicationException;
import com.chatz.application.sticker.StickerService;
import com.chatz.domain.sticker.Sticker;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/stickers")
public class StickerController {
    private final StickerService stickers;

    public StickerController(StickerService stickers) {
        this.stickers = stickers;
    }

    @GetMapping
    public List<Sticker> list(@AuthenticationPrincipal UserPrincipal principal) {
        return stickers.list(principal.id());
    }

    @PostMapping
    public ResponseEntity<Sticker> create(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) String name,
            @RequestParam(value = "file", required = false) MultipartFile file
    ) {
        if (file == null) {
            throw new ApplicationException("Selecione uma imagem para a figurinha", 400);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(stickers.create(principal.id(), name, file));
    }

    @PostMapping("/from-message")
    public ResponseEntity<Sticker> saveIncoming(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody SaveIncomingRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(stickers.saveIncoming(principal.id(),
                principal.role(), principal.sectorId(), textValue(request.messageId()), textValue(request.name())));
    }

    @DeleteMapping("/{id}")
    public Map<String, String> delete(@AuthenticationPrincipal UserPrincipal principal, @PathVariable String id) {
        stickers.delete(principal.id(), id);
        return Map.of("message", "Figurinha excluída com sucesso");
    }

    public record SaveIncomingRequest(JsonNode messageId, JsonNode name) {
    }

    private static String textValue(JsonNode value) {
        if (value == null || !value.isTextual()) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        return value.textValue();
    }
}
