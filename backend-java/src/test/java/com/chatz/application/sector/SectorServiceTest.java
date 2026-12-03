package com.chatz.application.sector;

import com.chatz.application.ApplicationException;
import com.chatz.domain.sector.Sector;
import com.chatz.domain.sector.SectorRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SectorServiceTest {
    @Mock
    private SectorRepository sectors;

    @Test
    void rejectsDuplicateSlugAndPreventsRemovingAUsedSector() {
        SectorService service = new SectorService(sectors);
        when(sectors.existsBySlug("suporte")).thenReturn(true);
        ApplicationException duplicate = assertThrows(ApplicationException.class,
                () -> service.create("Suporte", "suporte", null));
        assertEquals(409, duplicate.status());

        when(sectors.findById("sector-1")).thenReturn(Optional.of(sector()));
        when(sectors.countUsers("sector-1")).thenReturn(1L);
        ApplicationException inUse = assertThrows(ApplicationException.class,
                () -> service.deactivate("sector-1"));
        assertEquals(409, inUse.status());
    }

    private Sector sector() {
        Instant now = Instant.parse("2026-12-03T12:00:00Z");
        return new Sector("sector-1", "Suporte", "suporte", null, true, now, now);
    }
}
