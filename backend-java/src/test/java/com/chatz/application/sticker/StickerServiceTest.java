package com.chatz.application.sticker;

import com.chatz.application.ApplicationException;
import com.chatz.application.upload.UploadService;
import com.chatz.domain.auth.Role;
import com.chatz.domain.message.Message;
import com.chatz.domain.message.MessageAttachment;
import com.chatz.domain.message.MessageRepository;
import com.chatz.domain.sticker.Sticker;
import com.chatz.domain.sticker.StickerRepository;
import com.chatz.domain.ticket.Ticket;
import com.chatz.domain.ticket.TicketChannel;
import com.chatz.domain.ticket.TicketPriority;
import com.chatz.domain.ticket.TicketRepository;
import com.chatz.domain.ticket.TicketStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StickerServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-03T12:00:00Z");
    @Mock
    private StickerRepository stickers;
    @Mock
    private MessageRepository messages;
    @Mock
    private TicketRepository tickets;
    @Mock
    private UploadService uploads;

    @Test
    void createRejectsUnsupportedMimeTypes() {
        MockMultipartFile file = new MockMultipartFile("file", "sticker.gif", "image/gif", new byte[]{1});

        ApplicationException error = assertThrows(ApplicationException.class,
                () -> service().create("agent-1", "Cheer", file));

        assertEquals(400, error.status());
        verify(uploads, never()).upload(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void agentCannotSaveStickerFromUnassignedTicketInAnotherSector() {
        Message message = new Message("message-1", "", false,
                new MessageAttachment("/uploads/source.webp", "source.webp", "source.webp",
                        "image/webp", 8, "image", true),
                "ticket-1", "client-1", NOW,
                new Message.Sender("client-1", "Client", null, "CLIENT", null));
        Ticket ticket = new Ticket("ticket-1", "Ajuda", TicketStatus.WAITING, TicketPriority.MEDIUM,
                TicketChannel.WHATSAPP, "sector-2", "client-1", null, false, null, NOW, NOW, null);
        when(messages.findById("message-1")).thenReturn(Optional.of(message));
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket));
        when(tickets.isParticipant("ticket-1", "agent-1")).thenReturn(false);

        ApplicationException error = assertThrows(ApplicationException.class,
                () -> service().saveIncoming("agent-1", Role.AGENT, "sector-1", "message-1", "Favorita"));

        assertEquals(403, error.status());
        verify(uploads, never()).copy("source.webp", "source.webp", "image/webp", 8);
    }

    private StickerService service() {
        return new StickerService(stickers, messages, tickets, uploads);
    }
}
