package com.chatz.adapter.out.realtime;

import com.chatz.application.auth.TokenVerifier;
import com.chatz.application.auth.UserPresencePort;
import com.chatz.application.realtime.RealtimeEventPort;
import com.chatz.domain.auth.Role;
import com.chatz.domain.auth.User;
import com.chatz.domain.auth.UserRepository;
import com.chatz.domain.sector.SectorRepository;
import com.chatz.domain.ticket.Ticket;
import com.chatz.domain.ticket.TicketRepository;
import com.chatz.domain.ticket.TicketStatus;
import com.corundumstudio.socketio.AuthTokenResult;
import com.corundumstudio.socketio.Configuration;
import com.corundumstudio.socketio.SocketIOClient;
import com.corundumstudio.socketio.SocketIOServer;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.Collection;

@Component
public class SocketIoServerAdapter implements RealtimeEventPort, UserPresencePort {
    private static final Logger LOGGER = LoggerFactory.getLogger(SocketIoServerAdapter.class);
    private static final String USER_ID = "chatZ.userId";
    private static final String USER_NAME = "chatZ.userName";
    private static final String USER_ROLE = "chatZ.userRole";
    private static final String USER_SECTOR = "chatZ.userSector";
    private final SocketIOServer server;
    private final TokenVerifier tokens;
    private final UserRepository users;
    private final SectorRepository sectors;
    private final TicketRepository tickets;
    private final java.util.Set<String> allowedOrigins;

    public SocketIoServerAdapter(
            TokenVerifier tokens,
            UserRepository users,
            SectorRepository sectors,
            TicketRepository tickets,
            @Value("${chatz.socket.port:3002}") int port,
            @Value("${chatz.cors-origins}") String origins
    ) {
        Configuration configuration = new Configuration();
        configuration.setPort(port);
        configuration.setOrigin(null);
        configuration.setAllowHeaders("Authorization, Content-Type");
        this.server = new SocketIOServer(configuration);
        this.tokens = tokens;
        this.users = users;
        this.sectors = sectors;
        this.tickets = tickets;
        String configuredOrigins = unquote(origins);
        this.allowedOrigins = java.util.Arrays.stream(configuredOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        this.server.getNamespace("").addAuthTokenListener(this::authorize);
        this.server.addConnectListener(this::onConnect);
        this.server.addDisconnectListener(client -> LOGGER.debug("Socket disconnected: {}", userId(client)));
        this.server.addEventListener("ticket:join", String.class, (client, ticketId, ack) -> joinTicket(client, ticketId));
        this.server.addEventListener("ticket:leave", String.class, (client, ticketId, ack) -> {
            if (ticketId != null && !ticketId.isBlank()) {
                client.leaveRoom(ticketRoom(ticketId));
            }
        });
        this.server.addEventListener("typing:start", Map.class,
                (client, data, ack) -> updateTyping(client, data, true));
        this.server.addEventListener("typing:stop", Map.class,
                (client, data, ack) -> updateTyping(client, data, false));
    }

    @PostConstruct
    public void start() {
        server.start();
    }

    @PreDestroy
    public void stop() {
        server.stop();
    }

    @Override
    public boolean isUserConnected(String userId) {
        return server.getRoomOperations(userRoom(userId)).getClients().size() > 0;
    }

    @Override
    public boolean isConnected(String userId) {
        return isUserConnected(userId);
    }

    @Override
    public void emitToSector(String sectorId, String event, Object data) {
        if (sectorId != null) {
            server.getRoomOperations(sectorRoom(sectorId)).sendEvent(event, data);
        }
    }

    @Override
    public void emitToUser(String userId, String event, Object data) {
        if (userId != null) {
            server.getRoomOperations(userRoom(userId)).sendEvent(event, data);
        }
    }

    @Override
    public void emitToTicket(String ticketId, String event, Object data) {
        if (ticketId != null) {
            server.getRoomOperations(ticketRoom(ticketId)).sendEvent(event, data);
        }
    }

    @Override
    public void emitToTicketStaff(String ticketId, String event, Object data) {
        if (ticketId != null) {
            tickets.findStaffUserIds(ticketId).forEach(userId -> emitToUser(userId, event, data));
        }
    }

    @Override
    public void removeUnauthorizedTicketRoomMembers(String ticketId) {
        String room = ticketRoom(ticketId);
        Ticket ticket = tickets.findById(ticketId).orElse(null);
        Collection<SocketIOClient> clients = server.getRoomOperations(room).getClients();
        for (SocketIOClient client : clients) {
            String id = userId(client);
            if (ticket == null || id == null || !canView(id, client.get(USER_ROLE),
                    client.get(USER_SECTOR), ticket) && !tickets.isParticipant(ticketId, id)) {
                client.leaveRoom(room);
                client.sendEvent("ticket:access-revoked", Map.of("ticketId", ticketId));
            }
        }
    }

    private AuthTokenResult authorize(Object authToken, SocketIOClient client) {
        try {
            String origin = client.getHandshakeData().getHttpHeaders().get("Origin");
            if (origin != null && !allowedOrigins.contains("*") && !allowedOrigins.contains(origin)) {
                return new AuthTokenResult(false, "Origem não autorizada");
            }
            if (!(authToken instanceof Map<?, ?> auth) || !(auth.get("token") instanceof String token)
                    || token.isBlank()) {
                return new AuthTokenResult(false, "Token não fornecido");
            }
            TokenVerifier.Claims claims = tokens.verify(token);
            User user = users.findById(claims.subject()).orElse(null);
            if (user == null || !user.active()) {
                return new AuthTokenResult(false, "Usuário inativo");
            }
            client.set(USER_ID, user.id());
            client.set(USER_NAME, user.name());
            client.set(USER_ROLE, user.role().name());
            if (user.sectorId() != null) {
                client.set(USER_SECTOR, user.sectorId());
            }
            joinUserRooms(client);
            return AuthTokenResult.AuthTokenResultSuccess;
        } catch (RuntimeException exception) {
            LOGGER.debug("Socket.IO authorization rejected", exception);
            return new AuthTokenResult(false, "Token inválido");
        }
    }

    private void onConnect(SocketIOClient client) {
        String id = userId(client);
        if (id != null) {
            joinUserRooms(client);
        }
    }

    private void joinUserRooms(SocketIOClient client) {
        String id = userId(client);
        client.joinRoom(userRoom(id));
        String role = client.get(USER_ROLE);
        String sectorId = client.get(USER_SECTOR);
        if (Role.AGENT.name().equals(role) && sectorId != null) {
            client.joinRoom(sectorRoom(sectorId));
        } else if (Role.ADMIN.name().equals(role)) {
            sectors.findAll(true).forEach(item -> client.joinRoom(sectorRoom(item.sector().id())));
        }
        LOGGER.info("Socket connected: {} ({})", client.get(USER_NAME), role);
    }

    private void joinTicket(SocketIOClient client, String ticketId) {
        if (ticketId == null || ticketId.isBlank()) {
            return;
        }
        Ticket ticket = tickets.findById(ticketId).orElse(null);
        String userId = userId(client);
        if (ticket == null || userId == null || !canView(userId, client.get(USER_ROLE),
                client.get(USER_SECTOR), ticket) && !tickets.isParticipant(ticketId, userId)) {
            client.sendEvent("ticket:join-error", Map.of("ticketId", ticketId));
            return;
        }
        client.joinRoom(ticketRoom(ticketId));
        client.sendEvent("ticket:joined", Map.of("ticketId", ticketId));
    }

    private void updateTyping(SocketIOClient client, Map<?, ?> data, boolean typing) {
        Object rawTicketId = data.get("ticketId");
        if (!(rawTicketId instanceof String ticketId) || ticketId.isBlank()) {
            return;
        }
        String room = ticketRoom(ticketId);
        if (!client.getAllRooms().contains(room)) {
            return;
        }
        Ticket ticket = tickets.findById(ticketId).orElse(null);
        String userId = userId(client);
        if (ticket == null || userId == null || !canView(userId, client.get(USER_ROLE),
                client.get(USER_SECTOR), ticket) && !tickets.isParticipant(ticketId, userId)) {
            client.leaveRoom(room);
            client.sendEvent("ticket:access-revoked", Map.of("ticketId", ticketId));
            return;
        }
        Map<String, Object> payload = new HashMap<>();
        payload.put("ticketId", ticketId);
        payload.put("userId", userId);
        payload.put("userName", client.get(USER_NAME));
        payload.put("userRole", client.get(USER_ROLE));
        payload.put("typing", typing);
        server.getRoomOperations(room).sendEvent("typing:update", client, payload);
    }

    private boolean canView(String userId, String role, String sectorId, Ticket ticket) {
        if (Role.ADMIN.name().equals(role)) {
            return true;
        }
        if (Role.CLIENT.name().equals(role)) {
            return ticket.clientId().equals(userId);
        }
        return Role.AGENT.name().equals(role) && (userId.equals(ticket.agentId())
                || ticket.agentId() == null && ticket.status() == TicketStatus.WAITING
                && sectorId != null && sectorId.equals(ticket.sectorId())
                && (ticket.requestedAgentId() == null || userId.equals(ticket.requestedAgentId())));
    }

    private String userId(SocketIOClient client) {
        return client.get(USER_ID);
    }

    private String userRoom(String userId) {
        return "user:" + userId;
    }

    private String sectorRoom(String sectorId) {
        return "sector:" + sectorId;
    }

    private String ticketRoom(String ticketId) {
        return "ticket:" + ticketId;
    }

    private String unquote(String value) {
        if (value != null && value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return value.substring(1, value.length() - 1);
            }
        }
        return value == null ? "" : value;
    }
}
