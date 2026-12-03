package com.chatz.application.auth;

import com.chatz.application.ApplicationException;
import com.chatz.domain.auth.AdminUserRepository;
import com.chatz.domain.auth.AgentStatus;
import com.chatz.domain.auth.Role;
import com.chatz.domain.auth.User;
import com.chatz.domain.auth.UserRepository;
import com.chatz.domain.sector.SectorRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserAdministrationServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-03T12:00:00Z");

    @Mock private UserRepository users;
    @Mock private AdminUserRepository adminUsers;
    @Mock private SectorRepository sectors;
    @Mock private PasswordHasher passwords;
    @Mock private UserPresencePort presence;

    private UserAdministrationService service;

    @BeforeEach
    void setUp() {
        service = new UserAdministrationService(users, adminUsers, sectors, passwords, presence,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void createsAgentWithNormalizedEmailAndHashedPassword() {
        when(sectors.existsById("sector-1")).thenReturn(true);
        when(users.findByEmail("agent@example.com")).thenReturn(Optional.empty());
        when(passwords.hash("secret1")).thenReturn("bcrypt-hash");
        when(adminUsers.createAgent("Ana Silva", "agent@example.com", "bcrypt-hash", "sector-1", NOW))
                .thenReturn(agent());

        User result = service.createAgent("Ana Silva", " AGENT@EXAMPLE.COM ", "secret1", "sector-1");

        assertEquals("agent-1", result.id());
        verify(adminUsers).createAgent("Ana Silva", "agent@example.com", "bcrypt-hash", "sector-1", NOW);
    }

    @Test
    void rejectsUnknownSectorAndDuplicateEmail() {
        when(sectors.existsById("missing")).thenReturn(false);
        ApplicationException noSector = assertThrows(ApplicationException.class,
                () -> service.createAgent("Agent", "a@example.com", "secret1", "missing"));
        assertEquals(404, noSector.status());

        when(sectors.existsById("sector-1")).thenReturn(true);
        when(users.findByEmail("agent@example.com")).thenReturn(Optional.of(agent()));
        ApplicationException duplicate = assertThrows(ApplicationException.class,
                () -> service.createAgent("Agent", "agent@example.com", "secret1", "sector-1"));
        assertEquals(409, duplicate.status());
    }

    @Test
    void changingRoleToAdminClearsSector() {
        when(users.findById("agent-1")).thenReturn(Optional.of(agent()));
        when(adminUsers.update(eq("agent-1"), any(), eq(NOW))).thenReturn(agent());

        service.update("agent-1", new UserAdministrationService.UpdateInput(
                false, null, false, null, false, null, true, Role.ADMIN, false, null, false, null
        ));

        verify(adminUsers).update(eq("agent-1"), org.mockito.ArgumentMatchers.argThat(changes ->
                changes.role() == Role.ADMIN && changes.sectorProvided() && changes.sectorId() == null), eq(NOW));
    }

    @Test
    void refusesToDeactivateCurrentAdminAndReportsAgentsOfflineWithoutSocketPresence() {
        ApplicationException selfDelete = assertThrows(ApplicationException.class,
                () -> service.deactivate("admin-1", "admin-1"));
        assertEquals(400, selfDelete.status());

        when(adminUsers.findAgents()).thenReturn(List.of(agent()));
        when(presence.isConnected("agent-1")).thenReturn(false);
        assertEquals(AgentStatus.OFFLINE, service.listAgents().get(0).status());
    }

    private User agent() {
        return new User("agent-1", "Ana Silva", Role.AGENT, true, "agent@example.com", "hash", null,
                null, null, AgentStatus.ONLINE, NOW, true, true, "ding", "sector-1", null, NOW);
    }
}
