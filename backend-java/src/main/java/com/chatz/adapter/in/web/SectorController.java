package com.chatz.adapter.in.web;

import com.chatz.application.ApplicationException;
import com.chatz.application.sector.SectorService;
import com.chatz.domain.sector.Sector;
import com.chatz.domain.sector.SectorRepository.Changes;
import com.chatz.domain.sector.SectorRepository.SectorUser;
import com.chatz.domain.sector.SectorRepository.SectorWithCounts;
import com.chatz.domain.sector.SectorRepository.SectorWithDetails;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/sectors")
public class SectorController {
    private final SectorService sectors;

    public SectorController(SectorService sectors) {
        this.sectors = sectors;
    }

    @GetMapping
    public List<SectorResponse> list(@RequestParam(required = false) String active) {
        return sectors.list("true".equals(active)).stream()
                .map(item -> SectorResponse.from(item.sector(),
                        new SectorCounts(item.users(), item.tickets()), null))
                .toList();
    }

    @GetMapping("/{id}")
    public SectorResponse get(@PathVariable String id) {
        SectorWithDetails result = sectors.get(id);
        return SectorResponse.from(result.sector(), new SectorCounts(null, result.tickets()), result.users());
    }

    @PostMapping
    public org.springframework.http.ResponseEntity<SectorResponse> create(@RequestBody CreateSectorRequest request) {
        return org.springframework.http.ResponseEntity.status(201)
                .body(SectorResponse.from(sectors.create(request.name(), request.slug(), request.description()), null, null));
    }

    @PatchMapping("/{id}")
    public SectorResponse update(@PathVariable String id, @RequestBody UpdateSectorRequest request) {
        return SectorResponse.from(sectors.update(id, request.toChanges()), null, null);
    }

    @DeleteMapping("/{id}")
    public SectorResponse deactivate(@PathVariable String id) {
        return SectorResponse.from(sectors.deactivate(id), null, null);
    }

    public record CreateSectorRequest(String name, String slug, String description) {
    }

    public record UpdateSectorRequest(JsonNode name, JsonNode description, JsonNode active) {
        Changes toChanges() {
            Boolean activeValue = null;
            if (active != null) {
                if (!active.isBoolean()) {
                    throw new ApplicationException("Dados inválidos", 400);
                }
                activeValue = active.booleanValue();
            }
            return new Changes(name != null, textValue(name, false),
                    description != null, textValue(description, true),
                    active != null, activeValue);
        }

        private String textValue(JsonNode value, boolean nullable) {
            if (value == null || value.isNull() && nullable) {
                return null;
            }
            if (value.isNull() || !value.isTextual()) {
                throw new ApplicationException("Dados inválidos", 400);
            }
            return value.textValue();
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SectorResponse(
            String id,
            String name,
            String slug,
            String description,
            boolean active,
            Instant createdAt,
            Instant updatedAt,
            @JsonProperty("_count") SectorCounts count,
            List<SectorUser> users
    ) {
        static SectorResponse from(Sector sector, SectorCounts count, List<SectorUser> users) {
            return new SectorResponse(sector.id(), sector.name(), sector.slug(), sector.description(),
                    sector.active(), sector.createdAt(), sector.updatedAt(), count, users);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SectorCounts(Long users, Long tickets) {
    }
}
