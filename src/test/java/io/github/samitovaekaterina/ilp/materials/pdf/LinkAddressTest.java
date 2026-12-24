package io.github.samitovaekaterina.ilp.materials.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LinkAddressTest {

    // The examples of RFC 3986, sections 5.4.1 and 5.4.2, whose addresses have no scheme of their own.
    @ParameterizedTest
    @CsvSource({
        "g, http://a/b/c/g",
        "./g, http://a/b/c/g",
        "g/, http://a/b/c/g/",
        "/g, http://a/g",
        "//g, http://g",
        "?y, http://a/b/c/d;p?y",
        "g?y, http://a/b/c/g?y",
        "'#s', http://a/b/c/d;p?q#s",
        "'g#s', http://a/b/c/g#s",
        "'g?y#s', http://a/b/c/g?y#s",
        ";x, http://a/b/c/;x",
        "g;x, http://a/b/c/g;x",
        "., http://a/b/c/",
        "./, http://a/b/c/",
        ".., http://a/b/",
        "../, http://a/b/",
        "../g, http://a/b/g",
        "../.., http://a/",
        "../../, http://a/",
        "../../g, http://a/g",
        "../../../g, http://a/g",
        "../../../../g, http://a/g",
        "/./g, http://a/g",
        "/../g, http://a/g",
        "g., http://a/b/c/g.",
        ".g, http://a/b/c/.g",
        "g.., http://a/b/c/g..",
        "..g, http://a/b/c/..g",
        "./../g, http://a/b/g",
        "./g/., http://a/b/c/g/",
        "g/./h, http://a/b/c/g/h",
        "g/../h, http://a/b/c/h",
        "g;x=1/./y, http://a/b/c/g;x=1/y",
        "g;x=1/../y, http://a/b/c/y",
        "g?y/./x, http://a/b/c/g?y/./x",
        "g?y/../x, http://a/b/c/g?y/../x",
        "'g#s/./x', http://a/b/c/g#s/./x",
        "'g#s/../x', http://a/b/c/g#s/../x"
    })
    void anAddressIsJoinedAsTheRuleSays(String address, String whole) {
        assertThat(LinkAddress.joined("http://a/b/c/d;p?q", address)).isEqualTo(whole);
    }

    @ParameterizedTest
    @CsvSource({
        // An empty part of a path stays: without it the address may name another file.
        "https://example.org/book/, media//lesson.mp4, https://example.org/book/media//lesson.mp4",
        "https://example.org/book/, /foo/../unit, https://example.org/unit",
        "https://example.org/book/, //media.example.org/a/../b, https://media.example.org/b",
        "https://example.org, unit, https://example.org/unit",
        "https://example.org, ../unit, https://example.org/unit",
        "https://example.org?a=b, unit, https://example.org/unit",
        "https://example.org/my books/, unit 1.pdf, https://example.org/my%20books/unit%201.pdf",
        "https://example.org/book/, a%zz, https://example.org/book/a%zz",
        "file:book/, unit, file:book/unit",
        // A space or a line break around an address is no part of it.
        "' https://example.org/book/ ', ' unit ', https://example.org/book/unit",
        "https://example.org/book/, '\n?a=b', https://example.org/book/?a=b",
        "https://example.org/book/, ' https://other.org/a', https://other.org/a",
        "https://example.org/book/, '\u00A0\u2007unit\u202F\u200B', https://example.org/book/unit",
        "'\uFEFFhttps://example.org/book/\u00A0', unit, https://example.org/book/unit",
        // These are whole already, or there is nothing to join them to.
        "https://example.org/book/, http:g, http:g",
        "https://example.org/book/, https://example.org/a/../b//c d, https://example.org/a/../b//c d",
        "https://example.org/book/, mailto:anna@example.org, mailto:anna@example.org",
        "/book/, unit, unit",
        "'', unit 1, unit 1",
        // An address of invisible characters alone names nothing.
        "https://example.org/book/, ' ', ''",
        "https://example.org/book/, '\u00A0', ''",
        "https://example.org/book/, '\u202F', ''",
        "https://example.org/book/, '\u200B', ''",
        "https://example.org/book/, '\uFEFF', ''",
        "https://example.org/book/, '\u2007\n', ''",
        "'', '\u00A0', ''",
        // A path without a slash at its beginning: above its first folder is the root.
        "file:book/, ../unit, file:/unit",
        "file:book/, chapter/../../unit, file:/unit",
        "file:book/, ../../unit, file:/unit",
        "file:book/, .., file:/",
        "file:/book/, ../unit, file:/unit",
        "'file:', ../unit, file:unit",
        "'file:', ./unit, file:unit"
    })
    void theBeginningIsAddedOnlyToAnAddressThatIsNotWhole(String beginning, String address, String whole) {
        assertThat(LinkAddress.joined(beginning, address)).isEqualTo(whole);
    }

    @Test
    void aLongAddressOfStepsIsJoinedToo() {
        String joined = LinkAddress.joined("https://example.org/", "a/../".repeat(100_000) + "b");

        assertThat(joined).isEqualTo("https://example.org/b");
    }
}
