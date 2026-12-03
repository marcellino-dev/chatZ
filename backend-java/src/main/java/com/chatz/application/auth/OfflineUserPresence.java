package com.chatz.application.auth;

public class OfflineUserPresence implements UserPresencePort {
    @Override
    public boolean isConnected(String userId) {
        return false;
    }
}
