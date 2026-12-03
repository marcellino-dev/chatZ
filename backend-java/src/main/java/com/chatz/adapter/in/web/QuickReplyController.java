package com.chatz.adapter.in.web;

import com.chatz.application.ApplicationException;
import com.chatz.application.quickreply.QuickReplyService;
import com.chatz.domain.quickreply.QuickReply;
import com.chatz.domain.quickreply.QuickReplyRepository.Changes;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/quick-replies")
public class QuickReplyController {
    private final QuickReplyService replies;

    public QuickReplyController(QuickReplyService replies) {
        this.replies = replies;
    }

    @GetMapping
    public List<QuickReply> list() {
        return replies.list();
    }

    @PostMapping
    public org.springframework.http.ResponseEntity<QuickReply> create(@RequestBody CreateQuickReplyRequest request) {
        return org.springframework.http.ResponseEntity.status(201)
                .body(replies.create(request.title(), request.content(), textValue(request.category(), true)));
    }

    @PatchMapping("/{id}")
    public QuickReply update(@PathVariable String id, @RequestBody UpdateQuickReplyRequest request) {
        return replies.update(id, request.toChanges());
    }

    @DeleteMapping("/{id}")
    public Map<String, String> delete(@PathVariable String id) {
        replies.delete(id);
        return Map.of("message", "Resposta pronta excluída com sucesso");
    }

    public record CreateQuickReplyRequest(String title, String content, JsonNode category) {
    }

    public record UpdateQuickReplyRequest(JsonNode title, JsonNode content, JsonNode category) {
        Changes toChanges() {
            return new Changes(title != null, textValue(title, false),
                    content != null, textValue(content, false),
                    category != null, textValue(category, true));
        }
    }

    private static String textValue(JsonNode value, boolean nullable) {
        if (value == null || value.isNull() && nullable) {
            return null;
        }
        if (value.isNull() || !value.isTextual()) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        return value.textValue();
    }
}
