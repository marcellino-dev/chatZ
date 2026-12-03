package com.chatz.domain.sector;

import java.util.List;
import java.util.Optional;

public interface SectorRepository {
    boolean existsById(String id);

    boolean existsBySlug(String slug);

    List<SectorWithCounts> findAll(boolean onlyActive);

    Optional<Sector> findById(String id);

    SectorWithDetails findDetails(String id);

    Sector create(String name, String slug, String description);

    Sector update(String id, Changes changes);

    long countUsers(String id);

    Sector deactivate(String id);

    record Changes(boolean nameProvided, String name, boolean descriptionProvided,
                   String description, boolean activeProvided, Boolean active) {
    }

    record SectorWithCounts(Sector sector, long users, long tickets) {
    }

    record SectorUser(String id, String name, String email, String role, boolean active) {
    }

    record SectorWithDetails(Sector sector, List<SectorUser> users, long tickets) {
    }
}
