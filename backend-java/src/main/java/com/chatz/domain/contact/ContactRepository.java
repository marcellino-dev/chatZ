package com.chatz.domain.contact;

import java.util.List;
import java.util.Optional;

public interface ContactRepository {
    List<Contact> findAll(String query);

    Optional<Contact> findById(String id);

    Optional<Contact> findByNormalizedPhone(String normalizedPhone);

    Contact create(String name, String phone, String normalizedPhone, String company);

    Contact update(String id, Changes changes);

    void delete(String id);

    boolean tagExists(String tagId);

    Contact addTag(String contactId, String tagId);

    Contact removeTag(String contactId, String tagId);

    void syncIdentity(Contact contact, String previousNormalizedPhone);

    void resetIdentity(String normalizedPhone);

    Optional<ContactUser> findUserByNormalizedPhone(String normalizedPhone);

    Optional<ContactUser> findClientByNormalizedPhone(String normalizedPhone);

    ContactUser createClient(String name, String normalizedPhone, String company);

    record ContactUser(String id, String role) {
    }

    record Changes(boolean nameProvided, String name, boolean phoneProvided, String phone,
                   String normalizedPhone, boolean companyProvided, String company) {
    }
}
