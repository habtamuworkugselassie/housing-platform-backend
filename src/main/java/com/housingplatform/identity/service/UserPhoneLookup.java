package com.housingplatform.identity.service;

import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.shared.util.PhoneNumberNormalizer;
import java.util.Optional;

/**
 * Finds a user by phone number however the number was typed or stored. New numbers are saved in
 * E.164, but older accounts hold them as typed (09…, +25109…), so a sign-in with 9… or +2519… has
 * to try those forms as well.
 */
public final class UserPhoneLookup {

    private UserPhoneLookup() {}

    public static Optional<User> find(UserRepository users, String phone) {
        if (phone == null || phone.isBlank() || phone.contains("@")) {
            return Optional.empty();
        }
        for (String form : PhoneNumberNormalizer.storedForms(phone)) {
            Optional<User> user = users.findByPhoneNumber(form);
            if (user != null && user.isPresent()) {
                return user;
            }
        }
        return Optional.empty();
    }

    /**
     * Sign-in codes are addressed to "the phone number or the email on the account": one key per
     * contact however it was typed. An email is lower-cased; a phone number takes its stored form.
     */
    public static String contactKey(String phoneOrEmail) {
        if (phoneOrEmail == null || phoneOrEmail.isBlank()) {
            return null;
        }
        return isEmail(phoneOrEmail)
                ? phoneOrEmail.trim().toLowerCase()
                : PhoneNumberNormalizer.canonical(phoneOrEmail);
    }

    public static boolean isEmail(String phoneOrEmail) {
        return phoneOrEmail != null && phoneOrEmail.contains("@");
    }

    /** The account a sign-in code is for: looked up by email when one was typed, else by phone. */
    public static Optional<User> findByPhoneOrEmail(UserRepository users, String phoneOrEmail) {
        if (isEmail(phoneOrEmail)) {
            Optional<User> user = users.findByEmail(phoneOrEmail.trim().toLowerCase());
            return user == null ? Optional.empty() : user;
        }
        return find(users, phoneOrEmail);
    }

    public static boolean exists(UserRepository users, String phone) {
        return find(users, phone).isPresent();
    }
}
