package com.chatz.adapter.in.web;

import com.chatz.adapter.in.security.UserPrincipal;
import com.chatz.application.ApplicationException;
import com.chatz.application.followup.FollowUpService;
import com.chatz.domain.followup.FollowUp;
import com.chatz.domain.followup.FollowUpView;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/follow-ups")
public class FollowUpController {
    private final FollowUpService followUps;

    public FollowUpController(FollowUpService followUps) {
        this.followUps = followUps;
    }

    @GetMapping("/mine")
    public List<FollowUpResponse> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) String ticketId,
            @RequestParam(required = false, defaultValue = "false") String includeClosed
    ) {
        if (!"true".equals(includeClosed) && !"false".equals(includeClosed)) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        return followUps.list(principal.id(), principal.sectorId(), principal.role(), ticketId,
                "true".equals(includeClosed)).stream().map(FollowUpResponse::from).toList();
    }

    @GetMapping("/mine/overdue-count")
    public Map<String, Long> overdueCount(@AuthenticationPrincipal UserPrincipal principal) {
        return Map.of("count", followUps.overdueCount(principal.id()));
    }

    @PostMapping
    public ResponseEntity<FollowUpResponse> create(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody CreateFollowUpRequest request
    ) {
        FollowUpView created = followUps.create(principal.id(), principal.sectorId(), principal.role(),
                textValue(request.ticketId()), instant(request.scheduledAt()), optionalText(request.note()));
        return ResponseEntity.status(HttpStatus.CREATED).body(FollowUpResponse.from(created));
    }

    @PatchMapping("/{id}")
    public FollowUpResponse update(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @RequestBody UpdateFollowUpRequest request
    ) {
        boolean scheduledAtProvided = request.scheduledAt() != null;
        boolean noteProvided = request.note() != null;
        if (!scheduledAtProvided && !noteProvided) {
            throw new ApplicationException("Informe o horário ou a observação para atualizar", 400);
        }
        return FollowUpResponse.from(followUps.update(principal.id(), principal.sectorId(), principal.role(), id,
                scheduledAtProvided ? instant(request.scheduledAt()) : null, scheduledAtProvided,
                noteProvided ? optionalText(request.note()) : null, noteProvided));
    }

    @PostMapping("/{id}/complete")
    public FollowUpResponse complete(@AuthenticationPrincipal UserPrincipal principal, @PathVariable String id) {
        return FollowUpResponse.from(followUps.complete(
                principal.id(), principal.sectorId(), principal.role(), id));
    }

    @PostMapping("/{id}/cancel")
    public FollowUpResponse cancel(@AuthenticationPrincipal UserPrincipal principal, @PathVariable String id) {
        return FollowUpResponse.from(followUps.cancel(
                principal.id(), principal.sectorId(), principal.role(), id));
    }

    public record CreateFollowUpRequest(JsonNode ticketId, JsonNode scheduledAt, JsonNode note) {
    }

    public record UpdateFollowUpRequest(JsonNode scheduledAt, JsonNode note) {
    }

    public record FollowUpResponse(
            String id,
            String ticketId,
            String creatorId,
            Instant scheduledAt,
            String note,
            Instant createdAt,
            Instant updatedAt,
            Instant completedAt,
            Instant cancelledAt,
            FollowUpTicket ticket
    ) {
        static FollowUpResponse from(FollowUpView view) {
            FollowUp followUp = view.followUp();
            return new FollowUpResponse(followUp.id(), followUp.ticketId(), followUp.creatorId(),
                    followUp.scheduledAt(), followUp.note(), followUp.createdAt(), followUp.updatedAt(),
                    followUp.completedAt(), followUp.cancelledAt(), new FollowUpTicket(
                    view.ticket().id(), view.ticket().subject(), view.ticket().status(),
                    view.clientName(), view.clientPhone(), view.clientProfilePictureUrl(), view.agentName(),
                    view.ticket().priority(), view.canOpen()));
        }
    }

    public record FollowUpTicket(
            String id,
            String subject,
            com.chatz.domain.ticket.TicketStatus status,
            String clientName,
            String clientPhone,
            String clientProfilePictureUrl,
            String agentName,
            com.chatz.domain.ticket.TicketPriority priority,
            boolean canOpen
    ) {
    }

    private static String textValue(JsonNode value) {
        if (value == null || !value.isTextual()) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        return value.textValue();
    }

    private static String optionalText(JsonNode value) {
        if (value == null) {
            return null;
        }
        return textValue(value);
    }

    private static Instant instant(JsonNode value) {
        String text = textValue(value);
        try {
            return OffsetDateTime.parse(text).toInstant();
        } catch (DateTimeParseException exception) {
            throw new ApplicationException("Dados inválidos", 400);
        }
    }
}
