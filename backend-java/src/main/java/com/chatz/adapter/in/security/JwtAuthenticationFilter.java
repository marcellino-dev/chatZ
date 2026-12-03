package com.chatz.adapter.in.security;

import com.chatz.application.auth.AuthException;
import com.chatz.application.auth.TokenVerifier;
import com.chatz.domain.auth.User;
import com.chatz.domain.auth.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final TokenVerifier tokens;
    private final UserRepository users;
    private final ObjectMapper objectMapper;

    public JwtAuthenticationFilter(TokenVerifier tokens, UserRepository users, ObjectMapper objectMapper) {
        this.tokens = tokens;
        this.users = users;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return "/".equals(request.getServletPath())
                || "/auth/login".equals(request.getServletPath())
                || !StringUtils.hasText(request.getHeader(HttpHeaders.AUTHORIZATION));
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization == null) {
            filterChain.doFilter(request, response);
            return;
        }
        if (!authorization.startsWith("Bearer ") || authorization.length() <= 7) {
            writeUnauthorized(response, "Formato de token inválido");
            return;
        }

        try {
            TokenVerifier.Claims claims = tokens.verify(authorization.substring(7));
            Optional<User> user = users.findById(claims.subject());
            if (user.isEmpty() || !user.get().active()) {
                writeUnauthorized(response, "Usuário inativo ou não encontrado");
                return;
            }

            User current = user.get();
            UserPrincipal principal = new UserPrincipal(current.id(), current.role(), current.sectorId());
            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(
                            principal,
                            null,
                            List.of(new SimpleGrantedAuthority("ROLE_" + current.role().name()))
                    );
            SecurityContextHolder.getContext().setAuthentication(authentication);
        } catch (AuthException exception) {
            writeUnauthorized(response, exception.getMessage());
            return;
        }
        filterChain.doFilter(request, response);
    }

    private void writeUnauthorized(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), java.util.Map.of("error", message));
    }
}
