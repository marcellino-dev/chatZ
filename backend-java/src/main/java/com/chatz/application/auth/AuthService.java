package com.chatz.application.auth;

import com.chatz.domain.auth.AgentStatus;
import com.chatz.domain.auth.Role;
import com.chatz.domain.auth.User;
import com.chatz.domain.auth.UserRepository;
import com.chatz.domain.auth.UserRepository.PreferenceChanges;
import com.chatz.domain.auth.UserRepository.ProfileChanges;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.regex.Pattern;

public class AuthService {
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern PHONE = Pattern.compile("^\\+?[\\d\\s().-]+$");

    private final UserRepository users;
    private final PasswordHasher passwords;
    private final TokenIssuer tokens;
    private final Clock clock;

    public AuthService(UserRepository users, PasswordHasher passwords, TokenIssuer tokens, Clock clock) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
        this.clock = clock;
    }

    public LoginResult login(String email, String password) {
        String normalizedEmail = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        if (normalizedEmail.isEmpty() || password == null || password.isEmpty()) {
            throw new AuthException("Credenciais inválidas", 401);
        }

        User user = users.findByEmail(normalizedEmail)
                .filter(candidate -> candidate.passwordHash() != null && candidate.active())
                .filter(candidate -> passwords.matches(password, candidate.passwordHash()))
                .orElseThrow(() -> new AuthException("Credenciais inválidas", 401));

        if (user.role() == Role.AGENT && user.status() == AgentStatus.OFFLINE) {
            user = users.activateAgentIfOffline(user.id(), Instant.now(clock));
        }
        return new LoginResult(tokens.issue(user.id(), user.role()), user);
    }

    public User me(String userId) {
        return users.findById(userId).orElseThrow(() -> new AuthException("Usuário não encontrado", 404));
    }

    public User updateProfile(String userId, ProfileChanges input) {
        if (!input.nameProvided() && !input.emailProvided() && !input.phoneProvided()) {
            throw new AuthException("Informe ao menos um campo para atualizar", 400);
        }

        String name = input.name();
        if (input.nameProvided()) {
            name = name == null ? "" : name.trim();
            if (name.length() < 2 || name.length() > 80) {
                throw new AuthException("Nome muito curto", 400);
            }
        }

        String email = input.email();
        if (input.emailProvided() && email != null) {
            email = email.trim().toLowerCase(Locale.ROOT);
            if (email.length() > 254 || !EMAIL.matcher(email).matches()) {
                throw new AuthException("Email inválido", 400);
            }
        }

        String phone = input.phone();
        if (input.phoneProvided() && phone != null) {
            phone = phone.trim();
            if (phone.length() > 25 || (!phone.isEmpty() && !PHONE.matcher(phone).matches())) {
                throw new AuthException("Telefone inválido", 400);
            }
            if (phone.isEmpty()) {
                phone = null;
            }
        }

        return users.updateProfile(userId, new ProfileChanges(
                input.nameProvided(), name,
                input.emailProvided(), email,
                input.phoneProvided(), phone
        ));
    }

    public User updateProfilePicture(String userId, String profilePictureUrl) {
        return users.updateProfilePicture(userId, profilePictureUrl);
    }

    public User changePassword(String userId, String currentPassword, String newPassword) {
        if (currentPassword == null || currentPassword.isEmpty()) {
            throw new AuthException("Senha atual obrigatória", 400);
        }
        if (newPassword == null || newPassword.length() < 8 || newPassword.length() > 128) {
            throw new AuthException("A nova senha deve ter no mínimo 8 caracteres", 400);
        }
        if (currentPassword.equals(newPassword)) {
            throw new AuthException("A nova senha deve ser diferente da senha atual", 400);
        }

        User user = me(userId);
        if (user.passwordHash() == null) {
            throw new AuthException("Conta sem senha para atualizar", 400);
        }
        if (!passwords.matches(currentPassword, user.passwordHash())) {
            throw new AuthException("Senha atual incorreta", 400);
        }
        users.updatePassword(userId, passwords.hash(newPassword), Instant.now(clock));
        return me(userId);
    }

    public User updateStatus(String userId, String value) {
        AgentStatus status;
        try {
            status = AgentStatus.valueOf(value);
        } catch (RuntimeException exception) {
            throw new AuthException("Dados inválidos", 400);
        }
        User user = me(userId);
        if (user.role() != Role.AGENT) {
            throw new AuthException("Sem permissão", 403);
        }
        if (user.status() == status) {
            return user;
        }
        return users.updateStatus(userId, status, Instant.now(clock));
    }

    public User updatePreferences(String userId, PreferenceChanges changes) {
        if (changes.soundEnabled() == null && changes.desktopNotifications() == null
                && changes.notificationSound() == null) {
            throw new AuthException("Informe ao menos uma preferência para atualizar", 400);
        }
        if (changes.notificationSound() != null
                && !switch (changes.notificationSound()) {
                    case "ding", "notification", "none" -> true;
                    default -> false;
                }) {
            throw new AuthException("Dados inválidos", 400);
        }
        return users.updatePreferences(userId, changes);
    }

    public record LoginResult(String token, User user) {
    }
}
