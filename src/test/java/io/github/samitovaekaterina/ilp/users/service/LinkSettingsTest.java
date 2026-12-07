package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.users.model.LinkPurpose;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LinkSettingsTest {

    @Test
    void aLinkIsTheAddressOfTheFrontEndThePathOfTheScreenAndTheValueAfterTheHashSign() {
        assertThat(settings("https://ilp.test").linkTo("/email-confirmation", "the-value"))
                .isEqualTo("https://ilp.test/email-confirmation#the-value");
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://ilp.test/", "https://ilp.test//", " https://ilp.test/ "})
    void slashesAtTheEndOfTheAddressAndSpacesAroundItDoNotGetIntoTheLink(String address) {
        assertThat(settings(address).linkTo("/email-confirmation", "the-value"))
                .isEqualTo("https://ilp.test/email-confirmation#the-value");
    }

    @Test
    void anAddressThatIsSetIsThere() {
        assertThat(settings("https://ilp.test").hasScreenAddress()).isTrue();
    }

    @Test
    void anAddressThatIsNotSetOrIsEmptyIsNotThere() {
        assertThat(settings(null).hasScreenAddress()).isFalse();
        assertThat(settings("").hasScreenAddress()).isFalse();
        assertThat(settings("   ").hasScreenAddress()).isFalse();
    }

    @Test
    void everyKindOfLinkWorksForItsOwnTime() {
        LinkSettings settings = settings("https://ilp.test");

        assertThat(settings.lifetimeOf(LinkPurpose.EMAIL_CONFIRMATION)).isEqualTo(Duration.ofHours(24));
        assertThat(settings.lifetimeOf(LinkPurpose.PASSWORD_RESET)).isEqualTo(Duration.ofHours(1));
    }

    private static LinkSettings settings(String screenAddress) {
        return new LinkSettings(screenAddress, Duration.ofHours(24), Duration.ofHours(1));
    }
}
