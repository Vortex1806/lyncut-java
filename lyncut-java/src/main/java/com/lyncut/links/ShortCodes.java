package com.lyncut.links;

import com.lyncut.shared.ValidationException;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class ShortCodes {

    /** 56 characters: no 0, 1, O, I, L or lowercase l, so codes survive being read aloud. */
    public static final String ALPHABET = "23456789abcdefghijkmnopqrstuvwxyzABCDEFGHJKMNPQRSTUVWXYZ";

    public static final int DEFAULT_LENGTH = 7;
    public static final int MIN_LENGTH = 4;
    public static final int MAX_LENGTH = 32;

    private static final Set<String> RESERVED = Set.of(
            "api", "healthz", "readyz", "auth", "admin", "login", "static", "links",
            "dashboard", "settings", "about", "terms", "privacy");

    private static final Pattern CUSTOM_CODE =
            Pattern.compile("^[" + ALPHABET + "]{" + MIN_LENGTH + "," + MAX_LENGTH + "}$");

    private static final SecureRandom RANDOM = new SecureRandom();

    private ShortCodes() {}

    public static String generate() {
        char[] code = new char[DEFAULT_LENGTH];
        for (int i = 0; i < code.length; i++) {
            code[i] = ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length()));
        }
        return new String(code);
    }

    public static String validateCustom(String value) {
        if (value == null || !CUSTOM_CODE.matcher(value).matches()) {
            throw new ValidationException("Custom code must be 4–32 characters and contain only allowed characters.");
        }
        if (RESERVED.contains(value.toLowerCase(Locale.ROOT))) {
            throw new ValidationException("This custom code is reserved.");
        }
        return value;
    }

    /** Path-variable check for /{shortCode} and /api/links/{shortCode}. */
    public static String requireValidParam(String value) {
        if (value == null || value.isEmpty() || value.length() > MAX_LENGTH) {
            throw new ValidationException("Invalid short code");
        }
        return value;
    }
}
