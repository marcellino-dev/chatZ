package com.chatz.application.whatsapp;

import java.util.Optional;

public interface WhatsAppProfilePort {
    Optional<String> fetchProfilePictureUrl(String phone);
}
