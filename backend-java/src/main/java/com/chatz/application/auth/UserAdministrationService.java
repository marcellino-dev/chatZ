package com.chatz.application.auth;

import com.chatz.application.ApplicationException;
import com.chatz.domain.auth.AdminUserRepository;
import com.chatz.domain.auth.AdminUserRepository.Changes;
import com.chatz.domain.auth.AgentStatus;
import com.chatz.domain.auth.Role;
import com.chatz.domain.auth.User;
import com.chatz.domain.auth.UserRepository;
import com.chatz.domain.sector.SectorRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class UserAdministrationService {
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private final UserRepository users;
    private final AdminUserRepository adminUsers;
    private final SectorRepository sectors;
    private final PasswordHasher passwords;
    private final UserPresencePort presence;
    private final Clock clock;

    public UserAdministrationService(
            UserRepository users,
            AdminUserRepository adminUsers,
            SectorRepository sectors,
            PasswordHasher passwords,
            UserPresencePort presence,
            Clock clock
    ) {
        this.users = users;
        this.adminUsers = adminUsers;
        this.sectors = sectors;
        this.passwords = passwords;
        this.presence = presence;
        this.clock = clock;
    }

    public User createAgent(String name, String email, String password, String sectorId) {
        String normalizedEmail = normalizeEmail(email);
        if (name == null || name.length() < 2 || name.length() > 80) {
            throw new ApplicationException("Nome muito curto", 400);
        }
        if (password == null || password.length() < 6) {
            throw new ApplicationException("Senha deve ter no mínimo 6 caracteres", 400);
        }
        if (sectorId == null || sectorId.isBlank()) {
            throw new ApplicationException("Atendente precisa ter um setor", 400);
        }
        if (!sectors.existsById(sectorId)) {
            throw new ApplicationException("Setor não encontrado", 404);
        }
        if (users.findByEmail(normalizedEmail).isPresent()) {
            throw new ApplicationException("Email já cadastrado", 409);
        }
        return adminUsers.createAgent(name, normalizedEmail, passwords.hash(password),
                sectorId, Instant.now(clock));
    }

    public List<User> listAgents() {
        return adminUsers.findAgents().stream()
                .map(user -> presence.isConnected(user.id()) ? user : withStatus(user, AgentStatus.OFFLINE))
                .toList();
    }

    public User update(String id, UpdateInput input) {
        User existing = users.findById(id)
                .orElseThrow(() -> new ApplicationException("Usuário não encontrado", 404));
        if (!input.nameProvided() && !input.emailProvided() && !input.passwordProvided()
                && !input.roleProvided() && !input.sectorProvided() && !input.activeProvided()) {
            return existing;
        }
        if (input.nameProvided() && (input.name() == null || input.name().length() < 2
                || input.name().length() > 80)) {
            throw new ApplicationException("Nome muito curto", 400);
        }

        String email = input.emailProvided() && input.email() != null
                ? normalizeEmail(input.email())
                : input.email();
        if (input.emailProvided() && email != null && !email.equals(existing.email())
                && users.findByEmail(email).isPresent()) {
            throw new ApplicationException("Email já cadastrado", 409);
        }

        Role role = input.role();
        if (input.roleProvided() && role == null) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        String sectorId = input.sectorId();
        boolean sectorProvided = input.sectorProvided();
        if (input.roleProvided() && role == Role.ADMIN) {
            sectorId = null;
            sectorProvided = true;
        } else if (sectorProvided && sectorId != null && !sectorId.isBlank()
                && !sectors.existsById(sectorId)) {
            throw new ApplicationException("Setor não encontrado", 404);
        }

        String passwordHash = input.password();
        if (input.passwordProvided() && passwordHash != null && !passwordHash.isEmpty()) {
            passwordHash = passwords.hash(passwordHash);
        }
        return adminUsers.update(id, new Changes(
                input.nameProvided(), input.name(),
                input.emailProvided(), email,
                input.passwordProvided(), passwordHash,
                input.roleProvided(), role,
                sectorProvided, sectorId,
                input.activeProvided(), input.active()
        ), Instant.now(clock));
    }

    public User deactivate(String id, String currentUserId) {
        if (id.equals(currentUserId)) {
            throw new ApplicationException("Você não pode desativar a si mesmo", 400);
        }
        if (users.findById(id).isEmpty()) {
            throw new ApplicationException("Usuário não encontrado", 404);
        }
        return adminUsers.deactivate(id, Instant.now(clock));
    }

    private String normalizeEmail(String email) {
        String normalized = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() > 254 || !EMAIL.matcher(normalized).matches()) {
            throw new ApplicationException("Email inválido", 400);
        }
        return normalized;
    }

    private User withStatus(User user, AgentStatus status) {
        return new User(user.id(), user.name(), user.role(), user.active(), user.email(), user.passwordHash(),
                user.phone(), user.company(), user.profilePictureUrl(), status, user.statusChangedAt(),
                user.soundEnabled(), user.desktopNotifications(), user.notificationSound(),
                user.sectorId(), user.sector(), user.createdAt());
    }

    public record UpdateInput(
            boolean nameProvided, String name,
            boolean emailProvided, String email,
            boolean passwordProvided, String password,
            boolean roleProvided, Role role,
            boolean sectorProvided, String sectorId,
            boolean activeProvided, Boolean active
    ) {
    }
}
