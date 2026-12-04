package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class LeakedPasswordFileTest {

    private final LeakedPasswordFile file = new LeakedPasswordFile();

    @Test
    void aFrequentPasswordOfEnoughLengthIsFound() {
        assertThat(file.contains("123456789987654321")).isTrue();
    }

    @Test
    void aPasswordThatIsNotInTheListIsNotFound() {
        assertThat(file.contains("a quiet walk before breakfast")).isFalse();
    }

    @Test
    void theSameLettersInAnotherCaseAreAnotherPassword() {
        assertThat(file.contains("1q2w3e4r5t6y7u8i9o0p")).isTrue();
        assertThat(file.contains("1Q2W3E4R5T6Y7U8I9O0P")).isFalse();
    }

    @Test
    void aPasswordIsLookedUpByItsSha256HashInLowerCaseHex() {
        assertThat(LeakedPasswordFile.hashOf("123456789987654321"))
                .isEqualTo("5ffed2e1bd56b37e3a974a269a1c26a9af87f6854ca60448473a729256ee040f");
    }

    @Test
    void theFileHoldsOnlyHashesAndAsManyAsTheDocumentationSays() throws IOException {
        List<String> lines = new ClassPathResource(LeakedPasswordFile.RESOURCE)
                .getContentAsString(StandardCharsets.US_ASCII)
                .lines()
                .toList();

        assertThat(lines).hasSize(11157).doesNotHaveDuplicates().allMatch(line -> line.matches("[0-9a-f]{64}"));
    }
}
