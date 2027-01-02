package io.github.samitovaekaterina.ilp.common.json;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class FrozenJsonTest {

    @Test
    void theCopyIsEqualToTheValueAndKeepsNulls() {
        Map<String, Object> value =
                new HashMap<>(Map.of("text", "a", "number", 1, "share", new BigDecimal("0.5"), "yes", true));
        value.put("nothing", null);
        value.put("list", Arrays.asList("a", null, Map.of("deep", List.of(1))));

        assertThat(FrozenJson.copyOf(value)).isEqualTo(value).containsEntry("nothing", null);
        assertThat(FrozenJson.copyOf(null)).isNull();
    }

    @Test
    void aValueThatMustBeThereIsCopiedTheSameWayAndNullIsRefused() {
        assertThat(FrozenJson.copyOfRequired(Map.of("list", List.of(1)))).isEqualTo(Map.of("list", List.of(1)));
        assertThatNullPointerException()
                .isThrownBy(() -> FrozenJson.copyOfRequired(null))
                .withMessage("The value of a filled column is missing");
    }

    @Test
    void aLaterChangeOfTheValueDoesNotReachTheCopyAtAnyDepth() {
        List<Object> list = new ArrayList<>(List.of("a"));
        Map<String, Object> inner = new HashMap<>(Map.of("list", list));
        Map<String, Object> value = new HashMap<>(Map.of("parts", new ArrayList<>(List.of(inner))));
        Map<String, Object> copy = FrozenJson.copyOf(value);

        list.clear();
        inner.put("added", 1);
        value.clear();

        assertThat(copy).isEqualTo(Map.of("parts", List.of(Map.of("list", List.of("a")))));
    }

    @Test
    void theCopyCannotBeChangedAtAnyDepth() {
        Map<String, Object> copy = FrozenJson.copyOf(new HashMap<>(Map.of(
                "parts", new ArrayList<>(List.of(new HashMap<>(Map.of("key", new ArrayList<>(List.of("a")))))))));
        List<?> parts = (List<?>) copy.get("parts");
        Map<?, ?> part = (Map<?, ?>) parts.getFirst();
        List<?> key = (List<?>) part.get("key");

        assertThatThrownBy(copy::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(parts::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(part::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(key::clear).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void aNumberTakesTheFormInWhichJsonIsReadBack() {
        BigInteger huge = BigInteger.TWO.pow(63);
        BigDecimal exact = new BigDecimal("0.99999999999999999");

        assertThat(copyOf((byte) 5)).isEqualTo(5);
        assertThat(copyOf((short) 5)).isEqualTo(5);
        assertThat(copyOf(5L)).isEqualTo(5);
        assertThat(copyOf(BigInteger.valueOf(5))).isEqualTo(5);
        assertThat(copyOf(Integer.MIN_VALUE)).isEqualTo(Integer.MIN_VALUE);
        assertThat(copyOf(Integer.MAX_VALUE + 1L)).isEqualTo(2_147_483_648L);
        assertThat(copyOf(BigInteger.valueOf(Long.MAX_VALUE))).isEqualTo(Long.MAX_VALUE);
        assertThat(copyOf(huge)).isEqualTo(huge);
        assertThat(copyOf(0.1)).isEqualTo(new BigDecimal("0.1"));
        assertThat(copyOf(0.1f)).isEqualTo(new BigDecimal("0.1"));
        assertThat(copyOf(exact)).isEqualTo(exact);
        assertThat(copyOf(new BigDecimal("1E+5"))).isEqualTo(100_000);
        assertThat(copyOf(1.5e7)).isEqualTo(15_000_000);
        assertThat(copyOf(new BigDecimal("0.00"))).isEqualTo(new BigDecimal("0.00"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0E+999", "0E+1000", "-0E+1000", "0E+2000000000", "0E+2147483647"})
    void aZeroIsOneDigitWhateverItsPowerOfTenIs(String zero) {
        assertThat(copyOf(new BigDecimal(zero))).isEqualTo(0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1E+999", "-1E+999", "1E-1000"})
    void aNumberOfAThousandDigitsIsTheLongest(String longest) {
        BigDecimal number = new BigDecimal(longest);
        BigDecimal longer = number.scaleByPowerOfTen(number.scale() < 0 ? 1 : -1);

        assertThat(copyOf(number)).isNotNull();
        assertThatThrownBy(() -> copyOf(longer))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Not a number that can be read back: over 1000 digits");
    }

    @ParameterizedTest
    @MethodSource("notJson")
    void aValueThatIsNotJsonOrCanBeChangedIsRefused(Object value) {
        assertThatThrownBy(() -> copyOf(value))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("Not a ");
    }

    private static Stream<Object> notJson() {
        return Stream.of(
                new StringBuilder("a"),
                new AtomicInteger(1),
                new AtomicLong(1),
                new HeirOfBigDecimal("1.5"),
                new HeirOfBigInteger("15"),
                Double.NaN,
                Double.POSITIVE_INFINITY,
                Float.NaN,
                Map.of(1, "a number for a key"));
    }

    // An heir can change the value it gives, so it is refused though its parent is let in.
    private static class HeirOfBigDecimal extends BigDecimal {

        HeirOfBigDecimal(String number) {
            super(number);
        }
    }

    private static class HeirOfBigInteger extends BigInteger {

        HeirOfBigInteger(String number) {
            super(number);
        }
    }

    private static Object copyOf(Object value) {
        return FrozenJson.copyOf(Map.of("list", List.of(value))).get("list") instanceof List<?> list
                ? list.getFirst()
                : null;
    }
}
