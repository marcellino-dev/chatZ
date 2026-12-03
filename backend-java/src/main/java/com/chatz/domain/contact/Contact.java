package com.chatz.domain.contact;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record Contact(
        String id,
        String name,
        String phone,
        @JsonIgnore
        String normalizedPhone,
        String company,
        Instant createdAt,
        Instant updatedAt,
        List<TagRef> tags,
        String email,
        Long conversationsCount,
        Instant lastInteractionAt
) {
    public record TagRef(String id, String name) {
    }
}
