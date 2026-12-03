package com.chatz.application.contact;

import com.chatz.application.ApplicationException;
import com.chatz.domain.contact.Contact;
import com.chatz.domain.contact.ContactRepository;
import com.chatz.application.ticket.TicketService;
import com.chatz.application.realtime.RealtimeEventPort;
import com.chatz.domain.auth.Role;
import com.chatz.domain.sector.Sector;
import com.chatz.domain.sector.SectorRepository;
import com.chatz.domain.ticket.Ticket;
import com.chatz.domain.ticket.TicketChannel;
import com.chatz.domain.ticket.TicketPriority;
import com.chatz.domain.ticket.TicketRepository;
import com.chatz.domain.ticket.TicketStatus;
import com.chatz.domain.ticket.TicketView;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ContactServiceTest {
    @Mock
    private ContactRepository contacts;
    @Mock
    private TicketService tickets;
    @Mock
    private TicketRepository ticketRepository;
    @Mock
    private SectorRepository sectors;
    @Mock
    private RealtimeEventPort realtime;

    @Test
    void createNormalizesAndValidatesBrazilianPhone() {
        Contact expected = new Contact("contact-1", "Ana Silva", "(11) 99999-1234", "5511999991234",
                "Empresa", null, null, List.of(), null, null, null);
        when(contacts.create("Ana Silva", "(11) 99999-1234", "5511999991234", "Empresa"))
                .thenReturn(expected);

        Contact result = service().create(" Ana Silva ", "(11) 99999-1234", " Empresa ");

        assertEquals(expected, result);
        verify(contacts).create("Ana Silva", "(11) 99999-1234", "5511999991234", "Empresa");
    }

    @Test
    void createRejectsInvalidBrazilianAreaCode() {
        ApplicationException error = assertThrows(ApplicationException.class,
                () -> service().create("Ana Silva", "0011999991234", null));

        assertEquals(400, error.status());
    }

    @Test
    void createRejectsInvalidSubscriberNumber() {
        ApplicationException error = assertThrows(ApplicationException.class,
                () -> service().create("Ana Silva", "11119991234", null));

        assertEquals(400, error.status());
    }

    @Test
    void saveTicketClientCreatesContactWithTheTicketClientPhone() {
        TicketView ticket = new TicketView(null, null,
                new TicketView.UserRef("client-1", "Ana Silva", null, "Empresa",
                        "11999991234", "CLIENT", null),
                null, null, List.of(), List.of(), null);
        Contact created = new Contact("contact-1", "Ana Silva", "11999991234", "5511999991234",
                "Empresa", null, null, List.of(), null, null, null);
        when(tickets.get("agent-1", Role.AGENT, "sector-1", "ticket-1")).thenReturn(ticket);
        when(contacts.findByNormalizedPhone("5511999991234")).thenReturn(Optional.empty());
        when(contacts.create("Ana Silva", "11999991234", "5511999991234", "Empresa")).thenReturn(created);

        ContactService.SavedContact result = service().saveTicketClient(
                "agent-1", Role.AGENT, "sector-1", "ticket-1", null, null);

        assertEquals(created, result.contact());
        assertFalse(result.existing());
        verify(contacts).syncIdentity(created, null);
    }

    @Test
    void startConversationCreatesWhatsappTicketForAuthorizedAgent() {
        Contact contact = new Contact("contact-1", "Ana Silva", "11999991234", "5511999991234",
                "Empresa", null, null, List.of(), null, null, null);
        Instant now = Instant.parse("2026-12-03T12:00:00Z");
        Ticket created = new Ticket("ticket-1", "Atendimento direto - Ana Silva", TicketStatus.IN_PROGRESS,
                TicketPriority.MEDIUM, TicketChannel.WHATSAPP, "sector-1", "client-1",
                null, false, "agent-1", now, now, null);
        TicketView view = new TicketView(created, null, null, null, null, List.of(), List.of(), null);
        when(contacts.findById("contact-1")).thenReturn(Optional.of(contact));
        when(sectors.findById("sector-1")).thenReturn(Optional.of(
                new Sector("sector-1", "Suporte", "suporte", null, true, now, now)));
        when(contacts.findClientByNormalizedPhone("5511999991234"))
                .thenReturn(Optional.of(new ContactRepository.ContactUser("client-1", "CLIENT")));
        when(ticketRepository.findConversationTicket("5511999991234", "client-1")).thenReturn(Optional.empty());
        when(ticketRepository.findActiveTickets("client-1")).thenReturn(List.of());
        when(ticketRepository.createDirectConversation("Atendimento direto - Ana Silva",
                "sector-1", "client-1", "agent-1")).thenReturn(created);
        when(tickets.get("agent-1", Role.AGENT, "sector-1", "ticket-1")).thenReturn(view);

        TicketView result = service().startConversation("agent-1", Role.AGENT, "sector-1",
                "contact-1", null);

        assertEquals("ticket-1", result.ticket().id());
        verify(realtime).emitToSector("sector-1", "ticket:new", java.util.Map.of("id", "ticket-1"));
        verify(realtime).emitToUser("agent-1", "ticket:new", view);
        verify(ticketRepository).createDirectConversation("Atendimento direto - Ana Silva",
                "sector-1", "client-1", "agent-1");
    }

    private ContactService service() {
        return new ContactService(contacts, tickets, ticketRepository, sectors, realtime);
    }
}
