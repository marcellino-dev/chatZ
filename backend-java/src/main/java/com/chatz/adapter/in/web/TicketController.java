package com.chatz.adapter.in.web;

import com.chatz.adapter.in.security.UserPrincipal;
import com.chatz.application.ApplicationException;
import com.chatz.application.ticket.TicketCollaborationService;
import com.chatz.application.ticket.TicketService;
import com.chatz.application.ticket.TicketTransferService;
import com.chatz.domain.ticket.Ticket;
import com.chatz.domain.ticket.TicketNote;
import com.chatz.domain.ticket.TicketTransfer;
import com.chatz.domain.ticket.TicketView;
import com.chatz.domain.ticket.TicketHistoryView;
import com.chatz.domain.ticket.TicketStatus;
import com.chatz.domain.ticket.TicketPriority;
import com.chatz.domain.ticket.TicketChannel;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/tickets")
public class TicketController {
    private final TicketService tickets;
    private final TicketCollaborationService collaboration;
    private final TicketTransferService transfers;

    public TicketController(TicketService tickets, TicketCollaborationService collaboration,
                            TicketTransferService transfers) {
        this.tickets = tickets;
        this.collaboration = collaboration;
        this.transfers = transfers;
    }

    @PostMapping
    public ResponseEntity<TicketResponse> create(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody CreateTicketRequest request
    ) {
        TicketView created = tickets.create(principal.id(), principal.role(),
                textValue(request.subject(), false), textValue(request.priority(), true),
                textValue(request.sectorId(), false));
        return ResponseEntity.status(HttpStatus.CREATED).body(TicketResponse.from(created, false));
    }

    @GetMapping
    public List<TicketResponse> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String priority,
            @RequestParam(required = false) String sectorId,
            @RequestParam(required = false, defaultValue = "false") boolean mine
    ) {
        return tickets.list(principal.id(), principal.role(), principal.sectorId(), status, priority, sectorId, mine)
                .stream().map(view -> TicketResponse.from(view, true)).toList();
    }

    @GetMapping("/history")
    public List<TicketResponse> history(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String agentId
    ) {
        return tickets.listHistory(principal.id(), principal.role(), q, agentId)
                .stream().map(TicketResponse::fromHistory).toList();
    }

    @GetMapping("/{id}")
    public TicketResponse get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id
    ) {
        TicketView ticket = tickets.get(principal.id(), principal.role(), principal.sectorId(), id);
        List<TicketTransfer> history = transfers.history(principal.id(), principal.role(), principal.sectorId(), id);
        return TicketResponse.from(ticket, true, history);
    }

    @PostMapping("/{id}/transfers")
    public ResponseEntity<TransferResponse> transfer(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @RequestBody TransferRequest request
    ) {
        TicketTransferService.TransferResult result = transfers.transfer(principal.id(), principal.role(),
                principal.sectorId(), id, request.toUserId(), request.toSectorId(), request.reason());
        return ResponseEntity.ok(new TransferResponse(TicketResponse.from(result.ticket(), true), result.transfer()));
    }

    @GetMapping("/{id}/transfers")
    public List<TicketTransfer> transferHistory(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id
    ) {
        return transfers.history(principal.id(), principal.role(), principal.sectorId(), id);
    }

    @PatchMapping("/{id}/assign")
    public TicketResponse assign(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id
    ) {
        return TicketResponse.from(tickets.assign(principal.id(), principal.role(), principal.sectorId(), id), false);
    }

    @PatchMapping("/{id}/status")
    public TicketResponse updateStatus(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @RequestBody StatusRequest request
    ) {
        return TicketResponse.from(tickets.updateStatus(principal.id(), principal.role(),
                principal.sectorId(), id, textValue(request.status(), false)), false);
    }

    @PatchMapping("/{id}/priority")
    public TicketResponse updatePriority(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @RequestBody PriorityRequest request
    ) {
        return TicketResponse.from(tickets.updatePriority(principal.id(), principal.role(),
                principal.sectorId(), id, textValue(request.priority(), false)), false);
    }

    @GetMapping("/{id}/participants")
    public List<TicketView.Participant> listParticipants(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id
    ) {
        return collaboration.listParticipants(principal.id(), principal.role(), principal.sectorId(), id);
    }

    @PostMapping("/{id}/participants")
    public ResponseEntity<TicketView.Participant> addParticipant(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @RequestBody ParticipantRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(collaboration.addParticipant(
                principal.id(), principal.role(), id, textValue(request.userId(), false)));
    }

    @DeleteMapping("/{id}/participants/{userId}")
    public java.util.Map<String, Boolean> removeParticipant(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @PathVariable String userId
    ) {
        return collaboration.removeParticipant(principal.id(), principal.role(), id, userId);
    }

    @GetMapping("/{id}/notes")
    public List<TicketNote> listNotes(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id
    ) {
        return collaboration.listNotes(principal.id(), principal.role(), principal.sectorId(), id);
    }

    @PostMapping("/{id}/notes")
    public ResponseEntity<TicketNote> createNote(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @RequestBody NoteRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(collaboration.createNote(principal.id(),
                principal.role(), principal.sectorId(), id, textValue(request.content(), false)));
    }

    @PatchMapping("/{id}/notes/{noteId}")
    public TicketNote updateNote(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @PathVariable String noteId,
            @RequestBody NoteRequest request
    ) {
        return collaboration.updateNote(principal.id(), principal.role(), principal.sectorId(),
                id, noteId, textValue(request.content(), false));
    }

    @DeleteMapping("/{id}/notes/{noteId}")
    public java.util.Map<String, Boolean> deleteNote(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @PathVariable String noteId
    ) {
        return collaboration.deleteNote(principal.id(), principal.role(), principal.sectorId(), id, noteId);
    }

    @PostMapping("/{id}/tags")
    public List<TicketView.TagRef> addTag(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @RequestBody TagRequest request
    ) {
        return collaboration.addTag(principal.id(), principal.role(), principal.sectorId(),
                id, textValue(request.tagId(), false));
    }

    @DeleteMapping("/{id}/tags/{tagId}")
    public List<TicketView.TagRef> removeTag(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @PathVariable String tagId
    ) {
        return collaboration.removeTag(principal.id(), principal.role(), principal.sectorId(), id, tagId);
    }

    public record CreateTicketRequest(JsonNode subject, JsonNode priority, JsonNode sectorId) {
    }

    public record StatusRequest(JsonNode status) {
    }

    public record PriorityRequest(JsonNode priority) {
    }

    public record ParticipantRequest(JsonNode userId) {
    }

    public record NoteRequest(JsonNode content) {
    }

    public record TagRequest(JsonNode tagId) {
    }

    public record TransferRequest(String toUserId, String toSectorId, String reason) {
    }

    public record TransferResponse(TicketResponse ticket, TicketTransfer transfer) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TicketResponse(
            String id,
            String subject,
            TicketStatus status,
            TicketPriority priority,
            TicketChannel channel,
            String sectorId,
            String clientId,
            String requestedAgentId,
            boolean requestedAnyAgent,
            String agentId,
            Instant createdAt,
            Instant updatedAt,
            Instant closedAt,
            TicketView.SectorRef sector,
            TicketView.UserRef client,
            TicketView.UserRef agent,
            TicketView.UserRef requestedAgent,
            List<TicketView.Participant> participants,
            List<TicketView.TagRef> tags,
            @JsonProperty("_count") TicketCounts count,
            List<TicketTransfer> transfers,
            @JsonInclude(JsonInclude.Include.NON_NULL) LastMessage lastMessage
    ) {
        static TicketResponse from(TicketView view, boolean includeParticipants) {
            return from(view, includeParticipants, null, null);
        }

        static TicketResponse from(TicketView view, boolean includeParticipants, List<TicketTransfer> transfers) {
            return from(view, includeParticipants, transfers, null);
        }

        static TicketResponse fromHistory(TicketHistoryView history) {
            LastMessage lastMessage = history.lastMessageContent() == null
                    ? null : new LastMessage(history.lastMessageContent());
            return from(history.ticket(), true, null, lastMessage);
        }

        private static TicketResponse from(TicketView view, boolean includeParticipants,
                                           List<TicketTransfer> transfers, LastMessage lastMessage) {
            Ticket ticket = view.ticket();
            TicketCounts counts = view.messageCount() == null ? null : new TicketCounts(view.messageCount());
            return new TicketResponse(ticket.id(), ticket.subject(), ticket.status(), ticket.priority(),
                    ticket.channel(), ticket.sectorId(), ticket.clientId(), ticket.requestedAgentId(),
                    ticket.requestedAnyAgent(), ticket.agentId(), ticket.createdAt(), ticket.updatedAt(),
                    ticket.closedAt(), view.sector(), view.client(), view.agent(), view.requestedAgent(),
                    includeParticipants ? view.participants() : null, view.tags(), counts, transfers, lastMessage);
        }
    }

    public record TicketCounts(long messages) {
    }

    public record LastMessage(String content) {
    }

    private static String textValue(JsonNode value, boolean nullable) {
        if (value == null || value.isNull() && nullable) {
            return null;
        }
        if (value == null || value.isNull() || !value.isTextual()) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        return value.textValue();
    }
}
