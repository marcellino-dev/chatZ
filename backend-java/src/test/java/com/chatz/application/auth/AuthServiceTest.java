package com.chatz.application.auth;

import com.chatz.domain.auth.AgentStatus;
import com.chatz.domain.auth.Role;
import com.chatz.domain.auth.SectorSummary;
import com.chatz.domain.auth.User;
import com.chatz.domain.auth.UserRepository;
import com.chatz.domain.auth.UserRepository.ProfileChanges;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-03T12:00:00Z");

    @Mock
    private UserRepository users;
    @Mock
    private PasswordHasher passwords;
    @Mock
    private TokenIssuer tokens;

    private AuthService service;

    @BeforeEach
    void setUp() {
        service = new AuthService(users, passwords, tokens, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void loginNormalizesEmailAndIssuesCompatibleIdentity() {
        User user = user(Role.ADMIN, AgentStatus.ONLINE, true, "stored-hash");
        when(users.findByEmail("admin@example.com")).thenReturn(Optional.of(user));
        when(passwords.matches("correct", "stored-hash")).thenReturn(true);
        when(tokens.issue("user-1", Role.ADMIN)).thenReturn("signed-token");

        AuthService.LoginResult result = service.login(" ADMIN@example.com ", "correct");

        assertEquals("signed-token", result.token());
        assertEquals("user-1", result.user().id());
        verify(users, never()).activateAgentIfOffline(any(), any());
    }

    @Test
    void rejectsInactiveUsersAndBadPasswordsWithTheSameResponse() {
        when(users.findByEmail("inactive@example.com"))
                .thenReturn(Optional.of(user(Role.AGENT, AgentStatus.OFFLINE, false, "hash")));

        AuthException exception = assertThrows(
                AuthException.class,
                () -> service.login("inactive@example.com", "wrong")
        );

        assertEquals(401, exception.status());
        assertEquals("Credenciais inválidas", exception.getMessage());
        verify(passwords, never()).matches(any(), any());
    }

    @Test
    void successfulOfflineAgentLoginAtomicallyRefreshesStatusBeforeIssuingToken() {
        User offline = user(Role.AGENT, AgentStatus.OFFLINE, true, "hash");
        User online = user(Role.AGENT, AgentStatus.ONLINE, true, "hash");
        when(users.findByEmail("agent@example.com")).thenReturn(Optional.of(offline));
        when(passwords.matches("correct", "hash")).thenReturn(true);
        when(users.activateAgentIfOffline("user-1", NOW)).thenReturn(online);
        when(tokens.issue("user-1", Role.AGENT)).thenReturn("signed-token");

        AuthService.LoginResult result = service.login("agent@example.com", "correct");

        assertEquals(AgentStatus.ONLINE, result.user().status());
        verify(users).activateAgentIfOffline("user-1", NOW);
        verify(tokens).issue("user-1", Role.AGENT);
    }

    @Test
    void profileUpdatesNormalizeProvidedFieldsAndRejectEmptyPayload() {
        when(users.updateProfile(eq("user-1"), any())).thenAnswer(invocation -> {
            UserRepository.ProfileChanges changes = invocation.getArgument(1);
            assertEquals("Ana Silva", changes.name());
            assertEquals("ana@example.com", changes.email());
            assertEquals("+5511999999999", changes.phone());
            return user(Role.AGENT, AgentStatus.ONLINE, true, "hash");
        });

        service.updateProfile("user-1", new ProfileChanges(true, " Ana Silva ", true,
                "ANA@EXAMPLE.COM ", true, "+5511999999999"));
        verify(users).updateProfile(eq("user-1"), any());

        AuthException exception = assertThrows(
                AuthException.class,
                () -> service.updateProfile("user-1", new ProfileChanges(false, null, false, null, false, null))
        );
        assertEquals(400, exception.status());
    }

    @Test
    void profilePictureCanBeUpdatedOrRemoved() {
        User updated = user(Role.AGENT, AgentStatus.ONLINE, true, "hash");
        when(users.updateProfilePicture("user-1", "/uploads/photo.png"))
                .thenReturn(updated);
        when(users.updateProfilePicture("user-1", null)).thenReturn(updated);

        assertEquals(updated, service.updateProfilePicture("user-1", "/uploads/photo.png"));
        assertEquals(updated, service.updateProfilePicture("user-1", null));

        verify(users).updateProfilePicture("user-1", "/uploads/photo.png");
        verify(users).updateProfilePicture("user-1", null);
    }

    @Test
    void passwordChangesRequireCurrentPasswordAndHashTheReplacement() {
        User oldUser = user(Role.AGENT, AgentStatus.ONLINE, true, "old-hash");
        User updatedUser = user(Role.AGENT, AgentStatus.ONLINE, true, "new-hash");
        when(users.findById("user-1")).thenReturn(Optional.of(oldUser), Optional.of(updatedUser));
        when(passwords.matches("old-password", "old-hash")).thenReturn(true);
        when(passwords.hash("new-password")).thenReturn("new-hash");

        service.changePassword("user-1", "old-password", "new-password");

        verify(users).updatePassword("user-1", "new-hash", NOW);
    }

    private User user(Role role, AgentStatus status, boolean active, String passwordHash) {
        return new User(
                "user-1", "Ana Silva", role, active, "ana@example.com", passwordHash,
                null, null, null, status, NOW, true, true, "ding", "sector-1",
                new SectorSummary("sector-1", "Suporte", "suporte"), NOW
        );
    }
}
