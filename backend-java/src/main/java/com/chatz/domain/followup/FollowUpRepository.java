package com.chatz.domain.followup;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface FollowUpRepository {
    List<FollowUpView> findByCreator(String creatorId, String ticketId, boolean includeClosed, String userId);

    Optional<FollowUp> findById(String id);

    Optional<FollowUpView> findView(String id, String userId);

    long countOverdue(String creatorId, Instant now);

    FollowUp create(String ticketId, String creatorId, Instant scheduledAt, String note);

    int update(String id, String creatorId, Instant scheduledAt, boolean scheduledAtProvided,
               String note, boolean noteProvided);

    int complete(String id, String creatorId, Instant completedAt);

    int cancel(String id, String creatorId, Instant cancelledAt);
}
