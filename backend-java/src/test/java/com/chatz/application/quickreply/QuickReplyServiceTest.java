package com.chatz.application.quickreply;

import com.chatz.application.ApplicationException;
import com.chatz.domain.quickreply.QuickReply;
import com.chatz.domain.quickreply.QuickReplyRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class QuickReplyServiceTest {
    @Mock
    private QuickReplyRepository replies;

    @Test
    void trimsCreateFieldsAndPreservesNullableCategory() {
        Instant now = Instant.parse("2026-12-03T12:00:00Z");
        when(replies.create("Olá", "Como posso ajudar?", null))
                .thenReturn(new QuickReply("reply-1", "Olá", "Como posso ajudar?", null, now, now));

        QuickReply result = new QuickReplyService(replies).create(" Olá ", " Como posso ajudar? ", null);

        assertEquals("Olá", result.title());
        verify(replies).create("Olá", "Como posso ajudar?", null);
    }

    @Test
    void rejectsEmptyPatchAndMissingReply() {
        QuickReplyService service = new QuickReplyService(replies);
        when(replies.findById("missing")).thenReturn(Optional.empty());
        ApplicationException missing = assertThrows(ApplicationException.class,
                () -> service.update("missing", new QuickReplyRepository.Changes(true, "hi", false, null, false, null)));
        assertEquals(404, missing.status());

        ApplicationException empty = assertThrows(ApplicationException.class,
                () -> service.update("reply-1", new QuickReplyRepository.Changes(false, null, false, null, false, null)));
        assertEquals(400, empty.status());
    }
}
