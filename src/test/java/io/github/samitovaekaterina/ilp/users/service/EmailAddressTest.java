package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EmailAddressTest {

    @Test
    void capitalLettersBecomeSmall() {
        assertThat(EmailAddress.normalize("Anna.Learner@Example.COM")).isEqualTo("anna.learner@example.com");
    }

    @Test
    void spacesAroundTheAddressAreDropped() {
        assertThat(EmailAddress.normalize("  anna@example.com ")).isEqualTo("anna@example.com");
    }

    @Test
    void anAddressAlreadyInTheStoredFormStaysAsItIs() {
        assertThat(EmailAddress.normalize("anna+ilp@example.com")).isEqualTo("anna+ilp@example.com");
    }
}
