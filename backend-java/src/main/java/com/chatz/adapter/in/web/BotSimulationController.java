package com.chatz.adapter.in.web;

import com.chatz.application.bot.BotService;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/bot")
@ConditionalOnProperty(name = "chatz.bot.simulation-enabled", havingValue = "true")
public class BotSimulationController {
    private final BotService bot;

    public BotSimulationController(BotService bot) {
        this.bot = bot;
    }

    @PostMapping("/simulate")
    public BotService.BotReply simulate(@Valid @RequestBody SimulationRequest request) {
        return bot.process(request.phone(), request.message(), null);
    }

    public record SimulationRequest(
            @NotBlank @Size(min = 8) String phone,
            @NotBlank String message
    ) {
    }
}
