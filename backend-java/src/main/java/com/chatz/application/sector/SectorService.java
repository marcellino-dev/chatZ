package com.chatz.application.sector;

import com.chatz.application.ApplicationException;
import com.chatz.domain.sector.Sector;
import com.chatz.domain.sector.SectorRepository;
import com.chatz.domain.sector.SectorRepository.Changes;
import com.chatz.domain.sector.SectorRepository.SectorWithCounts;
import com.chatz.domain.sector.SectorRepository.SectorWithDetails;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.regex.Pattern;

@Service
public class SectorService {
    private static final Pattern SLUG = Pattern.compile("^[a-z0-9-]+$");
    private final SectorRepository sectors;

    public SectorService(SectorRepository sectors) {
        this.sectors = sectors;
    }

    public List<SectorWithCounts> list(boolean onlyActive) {
        return sectors.findAll(onlyActive);
    }

    public SectorWithDetails get(String id) {
        SectorWithDetails result = sectors.findDetails(id);
        if (result == null) {
            throw new ApplicationException("Setor não encontrado", 404);
        }
        return result;
    }

    public Sector create(String name, String slug, String description) {
        validateName(name, 60);
        if (slug == null || slug.length() < 2 || slug.length() > 40 || !SLUG.matcher(slug).matches()) {
            throw new ApplicationException("Slug deve conter apenas letras minúsculas, números e hífen", 400);
        }
        if (description != null && description.length() > 200) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        if (sectors.existsBySlug(slug)) {
            throw new ApplicationException("Já existe um setor com esse slug", 409);
        }
        return sectors.create(name, slug, description);
    }

    public Sector update(String id, Changes changes) {
        if (sectors.findById(id).isEmpty()) {
            throw new ApplicationException("Setor não encontrado", 404);
        }
        if (changes.nameProvided()) {
            validateName(changes.name(), 60);
        }
        if (changes.descriptionProvided() && changes.description() != null
                && changes.description().length() > 200) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        return sectors.update(id, changes);
    }

    public Sector deactivate(String id) {
        if (sectors.findById(id).isEmpty()) {
            throw new ApplicationException("Setor não encontrado", 404);
        }
        if (sectors.countUsers(id) > 0) {
            throw new ApplicationException("Não é possível deletar: setor tem atendentes vinculados", 409);
        }
        return sectors.deactivate(id);
    }

    private void validateName(String name, int maximum) {
        if (name == null || name.length() < 2 || name.length() > maximum) {
            throw new ApplicationException("Nome muito curto", 400);
        }
    }
}
