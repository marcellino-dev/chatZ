package com.chatz.application.performance;

import com.chatz.application.bot.WhatsAppTextPort;
import com.chatz.application.message.DeliveryException;
import com.chatz.domain.performance.TicketRatingRepository;
import com.chatz.domain.performance.TicketRatingRepository.RatingRequest;
import com.chatz.domain.performance.TicketRatingRepository.TicketRating;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class TicketRatingService {
    private static final Logger LOGGER = LoggerFactory.getLogger(TicketRatingService.class);
    private static final Pattern PROTOCOL_SCORE = Pattern.compile("^#([a-fA-F0-9]{8})\\s+([1-5])$");
    private static final Pattern SIMPLE_SCORE = Pattern.compile("^[1-5]$");
    private final TicketRatingRepository ratings;
    private final WhatsAppTextPort whatsapp;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public TicketRatingService(TicketRatingRepository ratings, WhatsAppTextPort whatsapp, Clock clock) {
        this.ratings = ratings;
        this.whatsapp = whatsapp;
        this.clock = clock;
    }

    public void request(String ticketId, Instant closedAt) {
        RatingRequest request = ratings.findRequest(ticketId).orElse(null);
        if (request == null || request.agentId() == null || !"WHATSAPP".equals(request.channel())
                || request.phone() == null || request.phone().isBlank()) {
            return;
        }
        byte[] bytes = new byte[4];
        String protocol = null;
        boolean created = false;
        for (int attempt = 0; attempt < 3 && !created; attempt++) {
            random.nextBytes(bytes);
            protocol = HexFormat.of().withUpperCase().formatHex(bytes);
            created = ratings.createPending(ticketId, request.agentId(), protocol, closedAt);
        }
        if (!created) {
            return;
        }
        try {
            whatsapp.sendText(request.phone(), "Como foi seu atendimento? Responda apenas com uma nota de 1 a 5. "
                    + "Se tiver mais de um pedido de avaliação pendente, envie a nota e o protocolo: #" + protocol + " 5");
        } catch (DeliveryException exception) {
            LOGGER.warn("Não foi possível solicitar avaliação do ticket {}", ticketId, exception);
        }
    }

    public Optional<String> captureAndReply(String phone, String rawMessage) {
        if (phone == null || rawMessage == null) {
            return Optional.empty();
        }
        String content = rawMessage.trim();
        Matcher protocolMatch = PROTOCOL_SCORE.matcher(content);
        boolean hasProtocol = protocolMatch.matches();
        if (!hasProtocol && !SIMPLE_SCORE.matcher(content).matches()) {
            return Optional.empty();
        }
        String normalizedPhone = phone.replaceAll("\\D", "");
        TicketRating rating;
        int score;
        if (hasProtocol) {
            rating = ratings.findByProtocol(protocolMatch.group(1).toUpperCase()).orElse(null);
            score = Integer.parseInt(protocolMatch.group(2));
            if (rating == null || !normalize(rating.phone()).equals(normalizedPhone)) {
                return sendReply(phone, "Não encontrei uma avaliação pendente para esse protocolo e telefone.");
            }
        } else {
            List<TicketRating> pending = ratings.findPendingByPhone(normalizedPhone);
            if (pending.isEmpty()) {
                return Optional.empty();
            }
            if (pending.size() > 1) {
                return sendReply(phone, "Recebi mais de um pedido de avaliação. Envie a nota junto com o protocolo no formato #AB12CD34 5.");
            }
            rating = pending.get(0);
            score = Integer.parseInt(content);
        }
        if (rating.score() != null) {
            return sendReply(phone, "Essa avaliação já foi recebida. Obrigado!");
        }
        if (!ratings.recordScore(rating.id(), score, Instant.now(clock))) {
            return sendReply(phone, "Essa avaliação já foi recebida. Obrigado!");
        }
        return sendReply(phone, "Obrigado por avaliar nosso atendimento! Agradecemos pelo contato e estamos à disposição.");
    }

    private Optional<String> sendReply(String phone, String message) {
        whatsapp.sendText(phone, message);
        return Optional.of(message);
    }

    private String normalize(String phone) {
        return phone == null ? "" : phone.replaceAll("\\D", "");
    }
}
