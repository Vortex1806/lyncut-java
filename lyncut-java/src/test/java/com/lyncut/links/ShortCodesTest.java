package com.lyncut.links;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lyncut.shared.ValidationException;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ShortCodesTest {

    @Test
    void generatesSevenCharactersFromTheUnambiguousAlphabet() {
        for (int i = 0; i < 200; i++) {
            assertThat(ShortCodes.generate())
                    .hasSize(7)
                    .matches("^[23456789abcdefghijkmnopqrstuvwxyzABCDEFGHJKMNPQRSTUVWXYZ]+$");
        }
    }

    @Test
    void doesNotRepeatOverManyDraws() {
        Set<String> codes = new HashSet<>();
        for (int i = 0; i < 2000; i++) {
            codes.add(ShortCodes.generate());
        }
        assertThat(codes).hasSize(2000);
    }

    @Test
    void acceptsCodesWithinTheLengthBounds() {
        assertThat(ShortCodes.validateCustom("abcd")).isEqualTo("abcd");
        assertThat(ShortCodes.validateCustom("myCode23")).isEqualTo("myCode23");
        assertThat(ShortCodes.validateCustom("a".repeat(32))).hasSize(32);
    }

    @Test
    void rejectsCodesOutsideTheLengthBounds() {
        assertThatThrownBy(() -> ShortCodes.validateCustom("abc")).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> ShortCodes.validateCustom("a".repeat(33))).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> ShortCodes.validateCustom("")).isInstanceOf(ValidationException.class);
    }

    @Test
    void rejectsCharactersOutsideTheAlphabet() {
        for (String bad : new String[] {"has space", "slash/es", "emoji😀code", "c0de", "cIde", "cLde", "my-code"}) {
            assertThatThrownBy(() -> ShortCodes.validateCustom(bad))
                    .as(bad).isInstanceOf(ValidationException.class);
        }
    }

    @Test
    void rejectsReservedWordsCaseInsensitively() {
        for (String reserved : new String[] {"api", "API", "healthz", "admin"}) {
            assertThatThrownBy(() -> ShortCodes.validateCustom(reserved))
                    .as(reserved).isInstanceOf(ValidationException.class);
        }
    }
}
