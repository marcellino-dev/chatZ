package com.chatz.application.auth;

import com.chatz.application.ApplicationException;

public class AuthException extends ApplicationException {
    public AuthException(String message, int status) {
        super(message, status);
    }
}
