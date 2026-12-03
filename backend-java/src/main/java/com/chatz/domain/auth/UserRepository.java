package com.chatz.domain.auth;

import java.time.Instant;
import java.util.Optional;

public interface UserRepository {
    Optional<User> findByEmail(String email);

    Optional<User> findById(String id);

    User activateAgentIfOffline(String id, Instant changedAt);

    User updateProfile(String id, ProfileChanges changes);

    User updateProfilePicture(String id, String profilePictureUrl);

    void updatePassword(String id, String passwordHash, Instant changedAt);

    User updateStatus(String id, AgentStatus status, Instant changedAt);

    User updatePreferences(String id, PreferenceChanges changes);

    record ProfileChanges(
            boolean nameProvided, String name,
            boolean emailProvided, String email,
            boolean phoneProvided, String phone
    ) {
    }

    record PreferenceChanges(
            Boolean soundEnabled,
            Boolean desktopNotifications,
            String notificationSound
    ) {
    }
}
