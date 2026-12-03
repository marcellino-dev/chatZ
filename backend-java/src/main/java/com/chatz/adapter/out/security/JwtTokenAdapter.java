package com.chatz.adapter.out.security;

import com.chatz.application.auth.AuthException;
import com.chatz.application.auth.TokenIssuer;
import com.chatz.application.auth.TokenVerifier;
import com.chatz.domain.auth.Role;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class JwtTokenAdapter implements TokenIssuer, TokenVerifier {
    private static final String HEADER = "{\"alg\":\"HS256\",\"typ\":\"JWT\"}";
    private static final Pattern EXPIRATION = Pattern.compile("^(\\d+)([smhdw]?)$");

    private final ObjectMapper objectMapper;
    private final byte[] secret;
    private final Duration lifetime;
    private final Clock clock;

    @Autowired
    public JwtTokenAdapter(
            ObjectMapper objectMapper,
            @Value("${chatz.jwt.secret}") String secret,
            @Value("${chatz.jwt.expires-in:7d}") String expiresIn
    ) {
        this(objectMapper, secret, expiresIn, Clock.systemUTC());
    }

    JwtTokenAdapter(ObjectMapper objectMapper, String secret, String expiresIn, Clock clock) {
        secret = unquote(secret);
        expiresIn = unquote(expiresIn);
        if (secret == null || secret.length() < 16) {
            throw new IllegalArgumentException("JWT_SECRET precisa ter no mínimo 16 caracteres");
        }
        this.objectMapper = objectMapper;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.lifetime = parseLifetime(expiresIn);
        this.clock = clock;
    }

    @Override
    public String issue(String subject, Role role) {
        long issuedAt = clock.instant().getEpochSecond();
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("sub", subject);
        claims.put("role", role.name());
        claims.put("iat", issuedAt);
        claims.put("exp", issuedAt + lifetime.toSeconds());
        String encodedHeader = encode(HEADER.getBytes(StandardCharsets.UTF_8));
        String encodedClaims = encode(writeJson(claims));
        String unsignedToken = encodedHeader + "." + encodedClaims;
        return unsignedToken + "." + sign(unsignedToken);
    }

    @Override
    public Claims verify(String token) {
        try {
            String[] parts = token.split("\\.", -1);
            if (parts.length != 3 || !MessageDigest.isEqual(
                    sign(parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII),
                    parts[2].getBytes(StandardCharsets.US_ASCII))) {
                throw invalidToken();
            }

            Map<?, ?> claims = objectMapper.readValue(
                    Base64.getUrlDecoder().decode(parts[1]),
                    Map.class
            );
            Object subject = claims.get("sub");
            Object role = claims.get("role");
            Object expiresAt = claims.get("exp");
            if (!(subject instanceof String subjectValue)
                    || !(role instanceof String roleValue)
                    || !(expiresAt instanceof Number expiration)
                    || expiration.longValue() <= clock.instant().getEpochSecond()) {
                throw invalidToken();
            }
            return new Claims(subjectValue, Role.valueOf(roleValue));
        } catch (AuthException exception) {
            throw exception;
        } catch (RuntimeException | IOException exception) {
            throw invalidToken();
        }
    }

    private String sign(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return encode(mac.doFinal(value.getBytes(StandardCharsets.US_ASCII)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Não foi possível assinar o token", exception);
        }
    }

    private byte[] writeJson(Object value) {
        try {
            return objectMapper.writeValueAsBytes(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Não foi possível gerar o token", exception);
        }
    }

    private String encode(byte[] value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private Duration parseLifetime(String value) {
        Matcher matcher = EXPIRATION.matcher(value == null ? "" : value.trim());
        if (!matcher.matches()) {
            throw new IllegalArgumentException("JWT_EXPIRES_IN inválido");
        }
        long amount = Long.parseLong(matcher.group(1));
        return switch (matcher.group(2)) {
            case "s", "" -> Duration.ofSeconds(amount);
            case "m" -> Duration.ofMinutes(amount);
            case "h" -> Duration.ofHours(amount);
            case "d" -> Duration.ofDays(amount);
            case "w" -> Duration.ofDays(Math.multiplyExact(amount, 7));
            default -> throw new IllegalArgumentException("JWT_EXPIRES_IN inválido");
        };
    }

    private AuthException invalidToken() {
        return new AuthException("Token inválido ou expirado", 401);
    }

    private String unquote(String value) {
        if (value != null && value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return value.substring(1, value.length() - 1);
            }
        }
        return value;
    }
}
