package com.chatz.domain.ticket;

import com.chatz.domain.ticket.TicketView.Participant;
import com.chatz.domain.ticket.TicketView.TagRef;

import java.util.List;
import java.util.Optional;

public interface TicketCollaborationRepository {
    Optional<ParticipantUser> findParticipantUser(String userId);

    Optional<Participant> findParticipant(String ticketId, String userId);

    List<Participant> findParticipants(String ticketId);

    boolean addParticipant(String ticketId, String userId, String addedById);

    int removeParticipant(String ticketId, String userId);

    List<TicketNote> findNotes(String ticketId);

    Optional<TicketNote> findNote(String ticketId, String noteId);

    TicketNote createNote(String ticketId, String authorId, String content);

    TicketNote updateNote(String ticketId, String noteId, String content);

    int deleteNote(String ticketId, String noteId);

    boolean tagExists(String tagId);

    List<TagRef> findTags(String ticketId);

    void addTag(String ticketId, String tagId);

    void removeTag(String ticketId, String tagId);

    record ParticipantUser(String id, String name, String email, String role, boolean active) {
    }
}
