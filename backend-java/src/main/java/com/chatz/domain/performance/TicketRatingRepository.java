package com.chatz.domain.performance;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface TicketRatingRepository {
    Optional<TicketRating> findByProtocol(String protocol);

    List<TicketRating> findPendingByPhone(String normalizedPhone);

    boolean createPending(String ticketId, String agentId, String protocol, Instant requestedAt);

    boolean recordScore(String ratingId, int score, Instant receivedAt);

    Optional<RatingRequest> findRequest(String ticketId);

    record TicketRating(String id, String protocol, Integer score, String phone) {
    }

    record RatingRequest(String ticketId, String agentId, String channel, String phone) {
    }
}
