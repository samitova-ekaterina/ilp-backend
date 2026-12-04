package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.AlphaChars;
import net.jqwik.api.constraints.StringLength;

class EmailAddressPropertyTest {

    @Property
    void theSameAddressInAnyLetterCaseIsStoredInOneForm(
            @ForAll @AlphaChars @StringLength(min = 1, max = 20) String name,
            @ForAll @AlphaChars @StringLength(min = 1, max = 20) String domain) {
        String typed = name + "@" + domain + ".com";

        String stored = EmailAddress.normalize(typed);

        assertThat(stored)
                .isEqualTo(EmailAddress.normalize(typed.toUpperCase(Locale.ROOT)))
                .isEqualTo(EmailAddress.normalize(typed.toLowerCase(Locale.ROOT)))
                .isEqualTo(EmailAddress.normalize(stored));
        assertThat(stored).isEqualTo(stored.toLowerCase(Locale.ROOT));
    }
}
