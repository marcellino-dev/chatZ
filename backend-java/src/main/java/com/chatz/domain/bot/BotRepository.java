package com.chatz.domain.bot;

import com.chatz.domain.sector.Sector;

import java.util.List;
import java.util.Optional;

public interface BotRepository {
    Optional<Conversation> findConversation(String phone);

    Conversation createConversation(String phone);

    void updateConversation(String id, String state, String sectorId, String ticketId);

    List<Sector> findActiveSectors();

    Optional<Sector> findSector(String id);

    List<Agent> findActiveAgents(String sectorId);

    record Agent(String id, String name) {
    }
}
