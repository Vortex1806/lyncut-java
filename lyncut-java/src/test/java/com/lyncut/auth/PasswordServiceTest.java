package com.lyncut.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PasswordServiceTest {

    private final PasswordService passwords = new PasswordService();

    @Test
    void roundTripsACorrectPassword() {
        String digest = passwords.hash("correct horse battery staple");
        assertThat(passwords.verify("correct horse battery staple", digest)).isTrue();
    }

    @Test
    void rejectsAWrongPassword() {
        String digest = passwords.hash("correct horse battery staple");
        assertThat(passwords.verify("Correct horse battery staple", digest)).isFalse();
        assertThat(passwords.verify("", digest)).isFalse();
    }

    @Test
    void producesADifferentDigestEachTime() {
        // A fresh salt per call: identical passwords must not leak that they are identical.
        assertThat(passwords.hash("same")).isNotEqualTo(passwords.hash("same"));
    }

    @Test
    void encodesArgon2idAndItsParametersInTheDigest() {
        assertThat(passwords.hash("x")).startsWith("$argon2id$v=19$m=32768,t=4,p=1$");
    }

    @Test
    void returnsFalseRatherThanThrowingOnAMalformedDigest() {
        assertThat(passwords.verify("x", "not-a-hash")).isFalse();
        assertThat(passwords.verify("x", "")).isFalse();
        assertThat(passwords.verify("x", null)).isFalse();
    }
}
