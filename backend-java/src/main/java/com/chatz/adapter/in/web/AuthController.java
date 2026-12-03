package com.chatz.adapter.in.web;

import com.chatz.adapter.in.security.UserPrincipal;
import com.chatz.application.auth.UserAdministrationService;
import com.chatz.application.auth.AuthException;
import com.chatz.application.auth.AuthService;
import com.chatz.domain.auth.AgentStatus;
import com.chatz.domain.auth.SectorSummary;
import com.chatz.domain.auth.User;
import com.chatz.domain.auth.Role;
import com.chatz.domain.auth.UserRepository.PreferenceChanges;
import com.chatz.domain.auth.UserRepository.ProfileChanges;
import com.chatz.application.upload.UploadService;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/auth")
public class AuthController {
    private static final long MAX_PROFILE_PICTURE_SIZE = 5L * 1024 * 1024;
    private static final List<String> PROFILE_PICTURE_MIME_TYPES = List.of("image/jpeg", "image/png", "image/webp");
    private final AuthService auth;
    private final UserAdministrationService userAdministration;
    private final UploadService uploads;

    public AuthController(AuthService auth, UserAdministrationService userAdministration,
                          UploadService uploads) {
        this.auth = auth;
        this.userAdministration = userAdministration;
        this.uploads = uploads;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        AuthService.LoginResult result = auth.login(request.email(), request.password());
        return new LoginResponse(result.token(), LoginUserResponse.from(result.user()));
    }

    @GetMapping("/me")
    public MeResponse me(@AuthenticationPrincipal UserPrincipal principal) {
        return MeResponse.from(auth.me(principal.id()));
    }

    @PatchMapping("/me")
    public MeResponse updateProfile(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody ProfileRequest request
    ) {
        return MeResponse.from(auth.updateProfile(principal.id(), request.toChanges()));
    }

    @PutMapping("/me/password")
    public Map<String, String> changePassword(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ChangePasswordRequest request
    ) {
        auth.changePassword(principal.id(), request.currentPassword(), request.newPassword());
        return Map.of("message", "Senha alterada com sucesso");
    }

    @PutMapping("/me/status")
    public StatusResponse updateStatus(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody StatusRequest request
    ) {
        User user = auth.updateStatus(principal.id(), request.status());
        return new StatusResponse(user.status(), user.statusChangedAt());
    }

    @PatchMapping("/me/preferences")
    public MeResponse updatePreferences(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody PreferencesRequest request
    ) {
        return MeResponse.from(auth.updatePreferences(principal.id(), request.toChanges()));
    }

    @PostMapping("/me/profile-picture")
    public MeResponse updateProfilePicture(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(value = "file", required = false) MultipartFile file
    ) {
        if (file == null || file.isEmpty()) {
            throw new AuthException("Selecione uma imagem", 400);
        }
        if (file.getSize() > MAX_PROFILE_PICTURE_SIZE) {
            throw new AuthException("A imagem deve ter no máximo 5 MB", 413);
        }
        String contentType = file.getContentType();
        if (!PROFILE_PICTURE_MIME_TYPES.contains(contentType)) {
            throw new AuthException("Use uma imagem JPG, PNG ou WEBP", 400);
        }
        try {
            String url = uploads.upload(file.getOriginalFilename(), contentType, file.getBytes()).url();
            return MeResponse.from(auth.updateProfilePicture(principal.id(), url));
        } catch (IOException exception) {
            throw new AuthException("Não foi possível ler a imagem enviada", 400);
        }
    }

    @DeleteMapping("/me/profile-picture")
    public MeResponse removeProfilePicture(@AuthenticationPrincipal UserPrincipal principal) {
        return MeResponse.from(auth.updateProfilePicture(principal.id(), null));
    }

    @PostMapping("/users")
    public org.springframework.http.ResponseEntity<AdminUserResponse> createAgent(
            @RequestBody CreateAgentRequest request
    ) {
        User user = userAdministration.createAgent(request.name(), request.email(), request.password(), request.sectorId());
        return org.springframework.http.ResponseEntity.status(201).body(AdminUserResponse.from(user));
    }

    @GetMapping("/users")
    public List<AgentListResponse> listAgents() {
        return userAdministration.listAgents().stream().map(AgentListResponse::from).toList();
    }

    @PatchMapping("/users/{id}")
    public AdminUserResponse updateAgent(
            @PathVariable String id,
            @RequestBody AdminUserUpdateRequest request
    ) {
        return AdminUserResponse.from(userAdministration.update(id, request.toChanges()));
    }

    @DeleteMapping("/users/{id}")
    public DeletedUserResponse deactivateUser(
            @PathVariable String id,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return DeletedUserResponse.from(userAdministration.deactivate(id, principal.id()));
    }

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password
    ) {
    }

    public record ChangePasswordRequest(
            @NotBlank String currentPassword,
            @NotBlank @Size(min = 8, max = 128) String newPassword
    ) {
    }

    public record StatusRequest(String status) {
    }

    public record CreateAgentRequest(String name, String email, String password, String sectorId) {
    }

    public record AdminUserUpdateRequest(
            JsonNode name,
            JsonNode email,
            JsonNode password,
            JsonNode role,
            JsonNode sectorId,
            JsonNode active
    ) {
        UserAdministrationService.UpdateInput toChanges() {
            String roleText = stringValue(role, "role", true);
            Role parsedRole = null;
            if (role != null && !role.isNull()) {
                try {
                    parsedRole = Role.valueOf(roleText);
                } catch (IllegalArgumentException exception) {
                    throw new AuthException("Dados inválidos", 400);
                }
                if (parsedRole == Role.CLIENT) {
                    throw new AuthException("Dados inválidos", 400);
                }
            }
            Boolean activeValue = null;
            if (active != null) {
                if (!active.isBoolean()) {
                    throw new AuthException("Dados inválidos", 400);
                }
                activeValue = active.booleanValue();
            }
            return new UserAdministrationService.UpdateInput(
                    name != null, stringValue(name, "name", false),
                    email != null, stringValue(email, "email", true),
                    password != null, stringValue(password, "password", true),
                    role != null, parsedRole,
                    sectorId != null, stringValue(sectorId, "sectorId", true),
                    active != null, activeValue
            );
        }
    }

    public record AdminUserResponse(
            String id, String name, String email, String phone, String role, boolean active,
            String sectorId, SectorSummary sector, Instant createdAt
    ) {
        static AdminUserResponse from(User user) {
            return new AdminUserResponse(user.id(), user.name(), user.email(), user.phone(),
                    user.role().name(), user.active(), user.sectorId(), user.sector(), user.createdAt());
        }
    }

    public record AgentListResponse(
            String id, String name, String email, String phone, String role, boolean active,
            String sectorId, AgentStatus status, Instant statusChangedAt, SectorSummary sector, Instant createdAt
    ) {
        static AgentListResponse from(User user) {
            return new AgentListResponse(user.id(), user.name(), user.email(), user.phone(),
                    user.role().name(), user.active(), user.sectorId(), user.status(),
                    user.statusChangedAt(), user.sector(), user.createdAt());
        }
    }

    public record DeletedUserResponse(String id, String name, String email, String role,
                                      boolean active, String sectorId) {
        static DeletedUserResponse from(User user) {
            return new DeletedUserResponse(user.id(), user.name(), user.email(),
                    user.role().name(), user.active(), user.sectorId());
        }
    }

    public record ProfileRequest(JsonNode name, JsonNode email, JsonNode phone) {
        ProfileChanges toChanges() {
            return new ProfileChanges(
                    name != null, textValue(name, "name", false),
                    email != null, textValue(email, "email", true),
                    phone != null, textValue(phone, "phone", true)
            );
        }
    }

    public record PreferencesRequest(
            JsonNode soundEnabled,
            JsonNode desktopNotifications,
            JsonNode notificationSound
    ) {
        PreferenceChanges toChanges() {
            return new PreferenceChanges(
                    booleanValue(soundEnabled, "soundEnabled"),
                    booleanValue(desktopNotifications, "desktopNotifications"),
                    stringValue(notificationSound, "notificationSound")
            );
        }
    }

    public record LoginResponse(String token, LoginUserResponse user) {
    }

    public record LoginUserResponse(
            String id,
            String name,
            String email,
            String role,
            String sectorId,
            String profilePictureUrl,
            AgentStatus status,
            Instant statusChangedAt,
            boolean soundEnabled,
            boolean desktopNotifications,
            String notificationSound,
            SectorSummary sector
    ) {
        static LoginUserResponse from(User user) {
            return new LoginUserResponse(
                    user.id(), user.name(), user.email(), user.role().name(), user.sectorId(),
                    user.profilePictureUrl(), user.status(), user.statusChangedAt(),
                    user.soundEnabled(), user.desktopNotifications(), user.notificationSound(),
                    user.sector()
            );
        }
    }

    public record MeResponse(
            String id,
            String name,
            String email,
            String phone,
            String role,
            boolean active,
            String sectorId,
            String profilePictureUrl,
            AgentStatus status,
            Instant statusChangedAt,
            boolean soundEnabled,
            boolean desktopNotifications,
            String notificationSound,
            SectorSummary sector,
            Instant createdAt
    ) {
        static MeResponse from(User user) {
            return new MeResponse(
                    user.id(), user.name(), user.email(), user.phone(), user.role().name(),
                    user.active(), user.sectorId(), user.profilePictureUrl(), user.status(),
                    user.statusChangedAt(), user.soundEnabled(), user.desktopNotifications(),
                    user.notificationSound(), user.sector(), user.createdAt()
            );
        }
    }

    public record StatusResponse(AgentStatus status, Instant statusChangedAt) {
    }

    private static String textValue(JsonNode value, String field, boolean nullable) {
        if (value == null) {
            return null;
        }
        if (value.isNull() && nullable) {
            return null;
        }
        if (!value.isTextual()) {
            throw new AuthException("Dados inválidos", 400);
        }
        return value.textValue();
    }

    private static String stringValue(JsonNode value, String field, boolean nullable) {
        if (value == null || value.isNull() && nullable) {
            return null;
        }
        if (value.isNull() || !value.isTextual()) {
            throw new AuthException("Dados inválidos", 400);
        }
        return value.textValue();
    }

    private static Boolean booleanValue(JsonNode value, String field) {
        if (value == null) {
            return null;
        }
        if (!value.isBoolean()) {
            throw new AuthException("Dados inválidos", 400);
        }
        return value.booleanValue();
    }

    private static String stringValue(JsonNode value, String field) {
        if (value == null) {
            return null;
        }
        if (!value.isTextual()) {
            throw new AuthException("Dados inválidos", 400);
        }
        return value.textValue();
    }
}
