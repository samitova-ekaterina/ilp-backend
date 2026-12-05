package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class Sha256Test {

    @Test
    void aTextGivesItsSha256HashInLowerCaseHex() {
        assertThat(Sha256.hex("123456789987654321"))
                .isEqualTo("5ffed2e1bd56b37e3a974a269a1c26a9af87f6854ca60448473a729256ee040f");
    }

    @Test
    void lettersOutsideTheLatinAlphabetAreHashedAsUtf8() {
        // The letter "e" with an acute accent: two bytes in UTF-8, one byte in the old Western encodings.
        assertThat(Sha256.hex("caf\u00e9"))
                .isEqualTo("850f7dc43910ff890f8879c0ed26fe697c93a067ad93a7d50f466a7028a9bf4e");
    }
}
