package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SignInMarkTest {

    private static final String HASH = "$argon2id$v=19$m=19456,t=2,p=1$c2FsdHNhbHRzYWx0c2FsdA$aGFzaGhhc2hoYXNoaGFzaA";

    private static final String EMAIL = "anna@example.com";

    @Test
    void theSameDataGiveTheSameMarkAndAnotherPasswordOrAnotherAddressAnotherMark() {
        assertThat(SignInMark.of(HASH, EMAIL)).isEqualTo(SignInMark.of(HASH, EMAIL));
        assertThat(SignInMark.of(HASH + "x", EMAIL)).isNotEqualTo(SignInMark.of(HASH, EMAIL));
        assertThat(SignInMark.of(HASH, "anna.new@example.com")).isNotEqualTo(SignInMark.of(HASH, EMAIL));
    }

    @Test
    void theBorderBetweenThePasswordAndTheAddressIsKeptInTheMark() {
        // Without a border between the two parts these two pairs would give one text.
        assertThat(SignInMark.of("hash-a", "b@example.com")).isNotEqualTo(SignInMark.of("hash-ab", "@example.com"));
    }

    @Test
    void theMarkIsAHashAndShowsNeitherTheStoredHashNorTheAddress() {
        String mark = SignInMark.of(HASH, EMAIL);

        assertThat(mark).isEqualTo(Sha256.hex(HASH + "\n" + EMAIL)).matches("[0-9a-f]{64}");
        assertThat(mark)
                .doesNotContain("argon2")
                .doesNotContain("c2FsdHNhbHRzYWx0c2FsdA")
                .doesNotContain("anna");
    }
}
