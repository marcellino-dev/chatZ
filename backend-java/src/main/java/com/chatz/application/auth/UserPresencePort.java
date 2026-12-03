package com.chatz.application.auth;

public interface UserPresencePort {
    boolean isConnected(String userId);
}
