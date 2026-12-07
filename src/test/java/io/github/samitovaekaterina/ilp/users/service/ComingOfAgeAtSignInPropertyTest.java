package io.github.samitovaekaterina.ilp.users.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.users.TestRegistration;
import io.github.samitovaekaterina.ilp.users.TestSignIn;
import io.github.samitovaekaterina.ilp.users.model.AgeGroup;
import io.github.samitovaekaterina.ilp.users.model.AppUser;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import org.springframework.test.util.ReflectionTestUtils;

class ComingOfAgeAtSignInPropertyTest {

    private static final String EMAIL = "anna.learner@example.com";

    // The registration stores the day, the sign-in compares it with today: the two must agree on every day.
    @Property
    void aPersonIsMovedAtSignInExactlyWhenTheMonthOfBirthSaysTheyAreAnAdult(
            @ForAll @IntRange(min = 2005, max = 2012) int yearOfBirth,
            @ForAll @IntRange(min = 1, max = 12) int monthOfBirth,
            @ForAll @IntRange(min = 0, max = 3650) int daysFromTheStartOfTheClock) {
        TestSignIn signIn = new TestSignIn();
        ComingOfAge comingOfAge = new ComingOfAge(YearMonth.of(yearOfBirth, monthOfBirth));
        AppUser person = signIn.registration.alreadyRegistered(EMAIL, TestRegistration.ID_OF_RUSSIAN);
        ReflectionTestUtils.setField(person, "ageGroup", AgeGroup.FROM_14_TO_17);
        ReflectionTestUtils.setField(person, "adultFrom", comingOfAge.adultFrom());
        signIn.clock.advance(Duration.ofDays(daysFromTheStartOfTheClock));
        LocalDate today = LocalDate.ofInstant(signIn.clock.instant(), ZoneOffset.UTC);

        signIn.service().signIn(EMAIL, TestRegistration.PASSWORD_OF_THE_OWNER);

        assertThat(person.getAgeGroup() == AgeGroup.ADULT).isEqualTo(comingOfAge.isAdultOn(today));
        assertThat(person.getAdultFrom() == null).isEqualTo(comingOfAge.isAdultOn(today));
    }
}
