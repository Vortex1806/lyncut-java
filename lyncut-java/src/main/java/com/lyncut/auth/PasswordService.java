package com.lyncut.auth;

import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * argon2id, m=32 MiB, t=4, p=1 (same parameters as the TS version, ~80 ms on a laptop;
 * re-measure on the production box). The digest is the standard PHC string, so hashes
 * created by the Node "argon2" package still verify.
 */
@Service
public class PasswordService {

    private static final int SALT_BYTES = 16;
    private static final int HASH_BYTES = 32;
    private static final int PARALLELISM = 1;
    private static final int MEMORY_KIB = 32_768;
    private static final int ITERATIONS = 4;

    private final Argon2PasswordEncoder encoder =
            new Argon2PasswordEncoder(SALT_BYTES, HASH_BYTES, PARALLELISM, MEMORY_KIB, ITERATIONS);

    public String hash(String password) {
        return encoder.encode(password);
    }

    /** Never throws: a malformed stored hash is simply "no match". */
    public boolean verify(String password, String passwordHash) {
        try {
            return passwordHash != null && !passwordHash.isEmpty() && encoder.matches(password, passwordHash);
        } catch (RuntimeException e) {
            return false;
        }
    }
}
