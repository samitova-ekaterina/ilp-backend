package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PasswordMarkTest {

    private static final String HASH = "$argon2id$v=19$m=19456,t=2,p=1$c2FsdHNhbHRzYWx0c2FsdA$aGFzaGhhc2hoYXNoaGFzaA";

    @Test
    void theSameHashGivesTheSameMarkAndAnotherHashAnotherMark() {
        assertThat(PasswordMark.of(HASH)).isEqualTo(PasswordMark.of(HASH));
        assertThat(PasswordMark.of(HASH + "x")).isNotEqualTo(PasswordMark.of(HASH));
    }

    @Test
    void theMarkIsAHashOfTheStoredHashAndShowsNothingOfIt() {
        String mark = PasswordMark.of(HASH);

        assertThat(mark).isEqualTo(Sha256.hex(HASH)).matches("[0-9a-f]{64}");
        assertThat(mark).doesNotContain("argon2").doesNotContain("c2FsdHNhbHRzYWx0c2FsdA");
    }
}
