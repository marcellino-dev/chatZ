package com.chatz.adapter.in.web;

import com.chatz.application.ApplicationException;
import com.chatz.application.contact.ContactService;
import com.chatz.application.contact.ContactService.SavedContact;
import com.chatz.adapter.in.security.UserPrincipal;
import com.chatz.domain.contact.Contact;
import com.chatz.domain.contact.ContactRepository.Changes;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/contacts")
public class ContactController {
    private final ContactService contacts;

    public ContactController(ContactService contacts) {
        this.contacts = contacts;
    }

    @GetMapping
    public List<Contact> list(@RequestParam(required = false) String q) {
        return contacts.list(q);
    }

    @GetMapping("/{id}")
    public Contact get(@PathVariable String id) {
        return contacts.get(id);
    }

    @GetMapping("/from-ticket/{ticketId}")
    public Object getTicketContact(@AuthenticationPrincipal UserPrincipal principal, @PathVariable String ticketId) {
        Contact contact = contacts.getTicketContact(principal.id(), principal.role(), principal.sectorId(), ticketId);
        return contact == null ? NullNode.getInstance() : contact;
    }

    @PostMapping("/from-ticket/{ticketId}")
    public ResponseEntity<SavedContact> saveTicketClient(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String ticketId,
            @RequestBody(required = false) SaveTicketContactRequest request
    ) {
        String name = request == null ? null : textValue(request.name());
        String company = request == null ? null : textValue(request.company());
        SavedContact result = contacts.saveTicketClient(principal.id(), principal.role(), principal.sectorId(),
                ticketId, name, company);
        return ResponseEntity.status(result.existing() ? HttpStatus.OK : HttpStatus.CREATED).body(result);
    }

    @PostMapping("/{id}/start-conversation")
    public ResponseEntity<TicketController.TicketResponse> startConversation(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String id,
            @RequestBody(required = false) StartConversationRequest request
    ) {
        String sectorId = request == null ? null : textValue(request.sectorId());
        var ticket = contacts.startConversation(principal.id(), principal.role(), principal.sectorId(), id, sectorId);
        return ResponseEntity.status(HttpStatus.CREATED).body(TicketController.TicketResponse.from(ticket, false));
    }

    @PostMapping
    public ResponseEntity<Contact> create(@RequestBody CreateContactRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(contacts.create(request.name(), request.phone(), request.company()));
    }

    @PatchMapping("/{id}")
    public Contact update(@PathVariable String id, @RequestBody UpdateContactRequest request) {
        boolean nameProvided = request.name() != null;
        boolean phoneProvided = request.phone() != null;
        boolean companyProvided = request.company() != null;
        return contacts.update(id, new Changes(nameProvided, textValue(request.name()),
                phoneProvided, textValue(request.phone()), null,
                companyProvided, textValue(request.company())));
    }

    @DeleteMapping("/{id}")
    public Map<String, String> delete(@PathVariable String id) {
        contacts.delete(id);
        return Map.of("message", "Contato excluído com sucesso");
    }

    @PostMapping("/{id}/tags/{tagId}")
    public Contact addTag(@PathVariable String id, @PathVariable String tagId) {
        return contacts.addTag(id, tagId);
    }

    @DeleteMapping("/{id}/tags/{tagId}")
    public Contact removeTag(@PathVariable String id, @PathVariable String tagId) {
        return contacts.removeTag(id, tagId);
    }

    public record CreateContactRequest(String name, String phone, String company) {
    }

    public record UpdateContactRequest(JsonNode name, JsonNode phone, JsonNode company) {
    }

    public record SaveTicketContactRequest(JsonNode name, JsonNode company) {
    }

    public record StartConversationRequest(JsonNode sectorId) {
    }

    private static String textValue(JsonNode value) {
        if (value == null) {
            return null;
        }
        if (!value.isTextual()) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        return value.textValue();
    }
}
