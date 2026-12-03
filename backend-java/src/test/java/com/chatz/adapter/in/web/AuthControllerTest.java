package com.chatz.adapter.in.web;

import com.chatz.adapter.in.security.UserPrincipal;
import com.chatz.application.auth.AuthException;
import com.chatz.application.auth.AuthService;
import com.chatz.application.auth.UserAdministrationService;
import com.chatz.application.upload.UploadService;
import com.chatz.domain.auth.AgentStatus;
import com.chatz.domain.auth.Role;
import com.chatz.domain.auth.SectorSummary;
import com.chatz.domain.auth.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {
    @Mock
    private AuthService auth;
    @Mock
    private UserAdministrationService users;
    @Mock
    private UploadService uploads;

    private AuthController controller;
    private final UserPrincipal principal = new UserPrincipal("user-1", Role.AGENT, "sector-1");

    @BeforeEach
    void setUp() {
        controller = new AuthController(auth, users, uploads);
    }

    @Test
    void profilePictureUploadStoresSupportedImageAndPersistsItsUrl() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "avatar.png", "image/png", new byte[]{1, 2, 3});
        when(uploads.upload("avatar.png", "image/png", new byte[]{1, 2, 3}))
                .thenReturn(new UploadService.UploadedFile(
                        "/uploads/avatar.png", "avatar.png", "avatar.png", "image/png", 3, "image"));
        when(auth.updateProfilePicture("user-1", "/uploads/avatar.png")).thenReturn(user());

        AuthController.MeResponse response = controller.updateProfilePicture(principal, file);

        assertEquals("/uploads/avatar.png", response.profilePictureUrl());
        verify(auth).updateProfilePicture("user-1", "/uploads/avatar.png");
    }

    @Test
    void profilePictureUploadRejectsUnsupportedMimeTypesAndOversizeFiles() {
        MockMultipartFile unsupported = new MockMultipartFile(
                "file", "avatar.gif", "image/gif", new byte[]{1});
        MockMultipartFile oversized = new MockMultipartFile(
                "file", "avatar.png", "image/png", new byte[5 * 1024 * 1024 + 1]);

        AuthException unsupportedError = assertThrows(AuthException.class,
                () -> controller.updateProfilePicture(principal, unsupported));
        AuthException oversizedError = assertThrows(AuthException.class,
                () -> controller.updateProfilePicture(principal, oversized));

        assertEquals(400, unsupportedError.status());
        assertEquals(413, oversizedError.status());
        verify(uploads, never()).upload(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void removingProfilePictureClearsStoredUrl() {
        when(auth.updateProfilePicture("user-1", null)).thenReturn(user());

        controller.removeProfilePicture(principal);

        verify(auth).updateProfilePicture("user-1", null);
    }

    private User user() {
        return new User("user-1", "Ana Silva", Role.AGENT, true, "ana@example.com", null,
                null, null, "/uploads/avatar.png", AgentStatus.ONLINE, Instant.parse("2026-12-03T12:00:00Z"),
                true, true, "ding", "sector-1", new SectorSummary("sector-1", "Suporte", "suporte"),
                Instant.parse("2026-12-03T12:00:00Z"));
    }
}
