package com.chatz.application.contact;

import com.chatz.application.ApplicationException;
import com.chatz.domain.contact.Contact;
import com.chatz.domain.contact.ContactRepository;
import com.chatz.domain.contact.ContactRepository.Changes;
import com.chatz.application.ticket.TicketService;
import com.chatz.application.realtime.RealtimeEventPort;
import com.chatz.domain.auth.Role;
import com.chatz.domain.ticket.TicketView;
import com.chatz.domain.ticket.Ticket;
import com.chatz.domain.ticket.TicketStatus;
import com.chatz.domain.ticket.TicketRepository;
import com.chatz.domain.sector.SectorRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class ContactService {
    private static final String INVALID_PHONE = "Informe um telefone brasileiro com DDD: 10 ou 11 dígitos, com ou sem o código 55";
    private final ContactRepository contacts;
    private final TicketService tickets;
    private final TicketRepository ticketRepository;
    private final SectorRepository sectors;
    private final RealtimeEventPort realtime;

    public ContactService(ContactRepository contacts, TicketService tickets,
                          TicketRepository ticketRepository, SectorRepository sectors,
                          RealtimeEventPort realtime) {
        this.contacts = contacts;
        this.tickets = tickets;
        this.ticketRepository = ticketRepository;
        this.sectors = sectors;
        this.realtime = realtime;
    }

    public List<Contact> list(String query) {
        String normalizedQuery = query == null ? null : query.trim();
        if (normalizedQuery != null && normalizedQuery.length() > 100) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        return contacts.findAll(normalizedQuery == null || normalizedQuery.isEmpty() ? null : normalizedQuery);
    }

    public Contact get(String id) {
        return findContact(id);
    }

    public Contact create(String name, String phone, String company) {
        String validName = validateName(name);
        String validPhone = validatePhone(phone);
        String normalizedPhone = normalizeBrazilianPhone(validPhone)
                .orElseThrow(() -> new ApplicationException(INVALID_PHONE, 400));
        String validCompany = validateCompany(company);
        Contact contact;
        try {
            contact = contacts.create(validName, validPhone, normalizedPhone, validCompany);
        } catch (DataIntegrityViolationException exception) {
            throw duplicatePhone(exception);
        }
        contacts.syncIdentity(contact, null);
        return contact;
    }

    public Contact update(String id, Changes changes) {
        Contact existing = findContact(id);
        if (!changes.nameProvided() && !changes.phoneProvided() && !changes.companyProvided()) {
            throw new ApplicationException("Informe ao menos um campo para atualizar", 400);
        }
        String name = changes.nameProvided() ? validateName(changes.name()) : null;
        String phone = changes.phoneProvided() ? validatePhone(changes.phone()) : null;
        String normalizedPhone = changes.phoneProvided()
                ? normalizeBrazilianPhone(phone).orElseThrow(() -> new ApplicationException(INVALID_PHONE, 400))
                : null;
        String company = changes.companyProvided() ? validateCompany(changes.company()) : null;
        Contact updated;
        try {
            updated = contacts.update(id, new Changes(changes.nameProvided(), name, changes.phoneProvided(), phone,
                    normalizedPhone, changes.companyProvided(), company));
        } catch (DataIntegrityViolationException exception) {
            throw duplicatePhone(exception);
        }
        contacts.syncIdentity(updated, existing.normalizedPhone());
        return updated;
    }

    public void delete(String id) {
        Contact existing = findContact(id);
        contacts.delete(id);
        contacts.resetIdentity(existing.normalizedPhone());
    }

    public Contact addTag(String contactId, String tagId) {
        findContact(contactId);
        if (!contacts.tagExists(tagId)) {
            throw new ApplicationException("Etiqueta não encontrada", 404);
        }
        return contacts.addTag(contactId, tagId);
    }

    public Contact removeTag(String contactId, String tagId) {
        findContact(contactId);
        return contacts.removeTag(contactId, tagId);
    }

    public Contact getTicketContact(String userId, Role role, String sectorId, String ticketId) {
        TicketView ticket = tickets.get(userId, role, sectorId, ticketId);
        if (ticket.client() == null || ticket.client().phone() == null) {
            return null;
        }
        String normalizedPhone = normalizePhone(ticket.client().phone());
        return contacts.findByNormalizedPhone(normalizedPhone).orElse(null);
    }

    public SavedContact saveTicketClient(String userId, Role role, String sectorId, String ticketId,
                                         String requestedName, String requestedCompany) {
        TicketView ticket = tickets.get(userId, role, sectorId, ticketId);
        if (ticket.client() == null || ticket.client().phone() == null) {
            throw new ApplicationException("O cliente não possui telefone cadastrado", 400);
        }
        String normalizedPhone = normalizePhone(ticket.client().phone());
        Contact existing = contacts.findByNormalizedPhone(normalizedPhone).orElse(null);
        String name = requestedName == null
                ? existing == null ? validateName(ticket.client().name()) : existing.name()
                : validateName(requestedName);
        boolean companyProvided = requestedCompany != null;
        String company = companyProvided
                ? validateCompany(requestedCompany)
                : existing == null ? validateCompany(ticket.client().company()) : existing.company();

        Contact contact;
        boolean wasExisting = existing != null;
        if (existing == null) {
            try {
                contact = contacts.create(name, ticket.client().phone(), normalizedPhone, company);
            } catch (DataIntegrityViolationException exception) {
                existing = contacts.findByNormalizedPhone(normalizedPhone).orElseThrow(() -> duplicatePhone(exception));
                contact = contacts.update(existing.id(), new Changes(true, name, false, null, null,
                        true, company));
                wasExisting = true;
            }
            contacts.syncIdentity(contact, null);
        } else {
            contact = contacts.update(existing.id(), new Changes(true, name, false, null, null,
                    companyProvided, company));
            contacts.syncIdentity(contact, existing.normalizedPhone());
        }
        return new SavedContact(contact, wasExisting);
    }

    @Transactional
    public TicketView startConversation(String userId, Role role, String userSectorId,
                                       String contactId, String requestedSectorId) {
        if (role != Role.ADMIN && role != Role.AGENT) {
            throw new ApplicationException("Sem permissão", 403);
        }
        Contact contact = findContact(contactId);
        String sectorId = requestedSectorId;
        if (role == Role.AGENT) {
            if (userSectorId == null || userSectorId.isBlank()) {
                throw new ApplicationException("Seu usuário não está vinculado a um setor", 400);
            }
            if (sectorId != null && !sectorId.equals(userSectorId)) {
                throw new ApplicationException("Você só pode iniciar conversas no seu setor", 403);
            }
            sectorId = userSectorId;
        }
        if (sectorId == null || sectorId.isBlank()) {
            throw new ApplicationException("Setor obrigatório", 400);
        }
        if (sectors.findById(sectorId).filter(sector -> sector.active()).isEmpty()) {
            throw new ApplicationException("Setor não encontrado ou inativo", 404);
        }

        String clientId = findOrCreateClient(contact);
        contacts.syncIdentity(contact, null);
        Ticket existing = ticketRepository.findConversationTicket(contact.normalizedPhone(), clientId)
                .orElseGet(() -> ticketRepository.findActiveTickets(clientId).stream().findFirst().orElse(null));
        if (existing != null) {
            if (!existing.sectorId().equals(sectorId)) {
                throw new ApplicationException("Esse contato já possui atendimento aberto em outro setor", 409);
            }
            boolean participant = ticketRepository.isParticipant(existing.id(), userId);
            if (role != Role.ADMIN && !userId.equals(existing.agentId())
                    && existing.agentId() != null && !participant) {
                throw new ApplicationException("Esse contato já possui outro atendimento em aberto", 409);
            }
            if (existing.agentId() == null) {
                boolean canAssign = role == Role.ADMIN || role == Role.AGENT
                        && existing.status() == TicketStatus.WAITING
                        && sectorId.equals(existing.sectorId())
                        && (existing.requestedAgentId() == null
                        || userId.equals(existing.requestedAgentId()));
                if (!canAssign) {
                    throw new ApplicationException("Este atendimento não está disponível para você", 403);
                }
                tickets.assign(userId, role, userSectorId, existing.id());
            }
            ticketRepository.upsertConversation(contact.normalizedPhone(), sectorId, existing.id());
            return tickets.get(userId, role, userSectorId, existing.id());
        }

        Ticket created = ticketRepository.createDirectConversation(
                "Atendimento direto - " + contact.name(), sectorId, clientId, userId);
        TicketView createdView = tickets.get(userId, role, userSectorId, created.id());
        realtime.emitToSector(sectorId, "ticket:new", java.util.Map.of("id", created.id()));
        realtime.emitToUser(userId, "ticket:new", createdView);
        return createdView;
    }

    private String findOrCreateClient(Contact contact) {
        var existingClient = contacts.findClientByNormalizedPhone(contact.normalizedPhone()).orElse(null);
        if (existingClient != null) {
            return existingClient.id();
        }
        try {
            return contacts.createClient(contact.name(), contact.normalizedPhone(), contact.company()).id();
        } catch (DataIntegrityViolationException exception) {
            var conflictingUser = contacts.findUserByNormalizedPhone(contact.normalizedPhone()).orElse(null);
            if (conflictingUser == null) {
                throw new ApplicationException("Esse telefone já está associado a outro usuário", 409, exception);
            }
            if (!Role.CLIENT.name().equals(conflictingUser.role())) {
                throw new ApplicationException("Esse telefone já está associado a um usuário da equipe", 409);
            }
            return conflictingUser.id();
        }
    }

    private Contact findContact(String id) {
        return contacts.findById(id).orElseThrow(() -> new ApplicationException("Contato não encontrado", 404));
    }

    private String validateName(String value) {
        String name = value == null ? "" : value.trim();
        if (name.length() < 2 || name.length() > 100) {
            throw new ApplicationException("Nome muito curto", 400);
        }
        return name;
    }

    private String validatePhone(String value) {
        String phone = value == null ? "" : value.trim();
        if (phone.length() < 10 || phone.length() > 25
                || !phone.matches("^\\+?[\\d\\s().-]+$")) {
            throw new ApplicationException("Telefone inválido", 400);
        }
        return phone;
    }

    private String normalizePhone(String phone) {
        return normalizeBrazilianPhone(phone)
                .orElseThrow(() -> new ApplicationException(INVALID_PHONE, 400));
    }

    private String validateCompany(String value) {
        if (value == null) {
            return null;
        }
        String company = value.trim();
        if (company.length() > 120) {
            throw new ApplicationException("Nome da empresa muito longo", 400);
        }
        return company.isEmpty() ? null : company;
    }

    private ApplicationException duplicatePhone(DataIntegrityViolationException cause) {
        return new ApplicationException("Já existe um contato com esse telefone", 409, cause);
    }

    static Optional<String> normalizeBrazilianPhone(String phone) {
        String digits = phone.replaceAll("\\D", "");
        String national;
        if (digits.length() == 10 || digits.length() == 11) {
            national = digits;
        } else if ((digits.length() == 12 || digits.length() == 13) && digits.startsWith("55")) {
            national = digits.substring(2);
        } else {
            return Optional.empty();
        }
        String areaCode = national.substring(0, 2);
        String subscriber = national.substring(2);
        boolean validSubscriber = subscriber.length() == 8 && subscriber.matches("^[2-9].*")
                || subscriber.length() == 9 && subscriber.startsWith("9");
        if (!isBrazilianAreaCode(areaCode) || !validSubscriber) {
            return Optional.empty();
        }
        return Optional.of("55" + national);
    }

    private static boolean isBrazilianAreaCode(String value) {
        try {
            int code = Integer.parseInt(value);
            return code >= 11 && code <= 19 || code == 21 || code == 22 || code == 24
                    || code == 27 || code == 28 || code >= 31 && code <= 35 || code == 37 || code == 38
                    || code >= 41 && code <= 49 || code == 51 || code == 53 || code == 54 || code == 55
                    || code >= 61 && code <= 69 || code >= 71 && code <= 75 || code == 77 || code == 79
                    || code >= 81 && code <= 89 || code >= 91 && code <= 99;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    public record SavedContact(Contact contact, boolean existing) {
    }
}
