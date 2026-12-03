package com.chatz.application.sticker;

import com.chatz.application.ApplicationException;
import com.chatz.application.upload.UploadService;
import com.chatz.application.upload.UploadService.UploadedFile;
import com.chatz.domain.auth.Role;
import com.chatz.domain.message.Message;
import com.chatz.domain.message.MessageAttachment;
import com.chatz.domain.message.MessageRepository;
import com.chatz.domain.sticker.Sticker;
import com.chatz.domain.sticker.StickerRepository;
import com.chatz.domain.ticket.Ticket;
import com.chatz.domain.ticket.TicketRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;

@Service
public class StickerService {
    private static final long MAX_FILE_SIZE = 5L * 1024 * 1024;
    private static final List<String> ALLOWED_MIME_TYPES = List.of("image/jpeg", "image/png", "image/webp");

    private final StickerRepository stickers;
    private final MessageRepository messages;
    private final TicketRepository tickets;
    private final UploadService uploads;

    public StickerService(StickerRepository stickers, MessageRepository messages,
                          TicketRepository tickets, UploadService uploads) {
        this.stickers = stickers;
        this.messages = messages;
        this.tickets = tickets;
        this.uploads = uploads;
    }

    public List<Sticker> list(String userId) {
        return stickers.findByUser(userId);
    }

    public Sticker create(String userId, String name, MultipartFile file) {
        String normalizedName = validateName(name);
        if (file == null || file.isEmpty()) {
            throw new ApplicationException("Selecione uma imagem para a figurinha", 400);
        }
        String mimetype = file.getContentType();
        validateFile(file.getSize(), mimetype);
        try {
            UploadedFile stored = uploads.upload(file.getOriginalFilename(), mimetype, file.getBytes());
            return createWithCleanup(stored, () -> stickers.create(normalizedName, stored.url(),
                    stored.filename(), stored.mimetype(), Math.toIntExact(stored.size()), userId, null));
        } catch (IOException exception) {
            throw new ApplicationException("Não foi possível ler o arquivo enviado", 400, exception);
        }
    }

    public Sticker saveIncoming(String userId, Role role, String sectorId, String messageId, String name) {
        String normalizedName = validateName(name);
        if (role != Role.ADMIN && role != Role.AGENT) {
            throw new ApplicationException("Sem permissão", 403);
        }
        Message message = messages.findById(messageId)
                .orElseThrow(() -> new ApplicationException("Mensagem não encontrada", 404));
        if (!Role.CLIENT.name().equals(message.sender().role())) {
            throw new ApplicationException("Só é possível favoritar figurinhas enviadas pelo cliente", 400);
        }
        Ticket ticket = tickets.findById(message.ticketId())
                .orElseThrow(() -> new ApplicationException("Conversa não encontrada", 404));
        if (role == Role.AGENT && !userId.equals(ticket.agentId())
                && !tickets.isParticipant(ticket.id(), userId)
                && !(ticket.agentId() == null && ticket.sectorId().equals(sectorId))) {
            throw new ApplicationException("Sem permissão", 403);
        }
        MessageAttachment attachment = compatibleAttachment(message.attachment());
        Sticker alreadySaved = stickers.findByUserAndSourceMessage(userId, message.id()).orElse(null);
        if (alreadySaved != null) {
            return alreadySaved;
        }

        UploadedFile copy = uploads.copy(attachment.filename(), attachment.originalName(),
                attachment.mimetype(), (long) attachment.size());
        return createWithCleanup(copy, () -> stickers.create(normalizedName, copy.url(), copy.filename(),
                copy.mimetype(), (int) attachment.size(), userId, message.id()));
    }

    public void delete(String userId, String stickerId) {
        stickers.delete(stickerId, userId);
    }

    private Sticker createWithCleanup(UploadedFile stored, Supplier<Sticker> persist) {
        try {
            return persist.get();
        } catch (RuntimeException exception) {
            try {
                uploads.delete(stored.filename());
            } catch (RuntimeException cleanupException) {
                exception.addSuppressed(cleanupException);
            }
            throw exception;
        }
    }

    private String validateName(String name) {
        String normalized = name == null ? "" : name.trim();
        if (normalized.isEmpty() || normalized.length() > 60) {
            throw new ApplicationException("Informe o nome da figurinha", 400);
        }
        return normalized;
    }

    private void validateFile(long size, String mimetype) {
        if (size > MAX_FILE_SIZE) {
            throw new ApplicationException("A figurinha deve ter no máximo 5 MB", 413);
        }
        if (!ALLOWED_MIME_TYPES.contains(mimetype)) {
            throw new ApplicationException("Use uma imagem JPG, PNG ou WEBP", 400);
        }
    }

    private MessageAttachment compatibleAttachment(MessageAttachment attachment) {
        if (attachment == null || !"image".equals(attachment.type()) || !Boolean.TRUE.equals(attachment.sticker())
                || attachment.url() == null || attachment.filename() == null
                || attachment.mimetype() == null || !attachment.mimetype().startsWith("image/")
                || !Double.isFinite(attachment.size()) || attachment.size() < 0
                || attachment.size() > Integer.MAX_VALUE) {
            throw new ApplicationException("A mensagem não contém uma figurinha compatível", 400);
        }
        String sourceFilename = Path.of(attachment.filename()).getFileName().toString();
        if (!sourceFilename.equals(attachment.filename())
                || !attachment.url().equals("/uploads/" + sourceFilename)) {
            throw new ApplicationException("Arquivo da figurinha inválido", 400);
        }
        return attachment;
    }
}
