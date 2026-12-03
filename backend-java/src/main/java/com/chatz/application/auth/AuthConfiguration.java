package com.chatz.application.auth;

import com.chatz.domain.auth.UserRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class AuthConfiguration {
    @Bean
    Clock applicationClock() {
        return Clock.systemUTC();
    }

    @Bean
    AuthService authService(UserRepository users, PasswordHasher passwords, TokenIssuer tokens, Clock clock) {
        return new AuthService(users, passwords, tokens, clock);
    }
}
