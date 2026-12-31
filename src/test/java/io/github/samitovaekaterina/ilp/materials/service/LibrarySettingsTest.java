package io.github.samitovaekaterina.ilp.materials.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.StandardEnvironment;

// Reads the setting from application.yaml too, so the line and the name of its variable are checked.
class LibrarySettingsTest {

    private final ApplicationContextRunner application = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withInitializer(LibrarySettingsTest::forgetTheVariablesOfTheComputer)
            .withUserConfiguration(LibraryConfig.class);

    // A developer may have the variable of the pause set: the tests name every value themselves.
    private static void forgetTheVariablesOfTheComputer(ConfigurableApplicationContext context) {
        MutablePropertySources sources = context.getEnvironment().getPropertySources();
        sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
    }

    @Test
    void withoutTheVariableTheFrontEndAsksAgainAfterASecond() {
        application.run(
                context -> assertThat(context.getBean(LibrarySettings.class)).isEqualTo(new LibrarySettings(1)));
    }

    @Test
    void theVariableNamesThePause() {
        application
                .withPropertyValues("ILP_MATERIALS_POLL_AFTER_SECONDS=5")
                .run(context ->
                        assertThat(context.getBean(LibrarySettings.class)).isEqualTo(new LibrarySettings(5)));
    }

    @Test
    void withAnEmptyVariableTheApplicationDoesNotStartAndTheSettingIsNamed() {
        application
                .withPropertyValues("ILP_MATERIALS_POLL_AFTER_SECONDS=")
                .run(context -> assertThat(context.getStartupFailure())
                        .hasRootCauseMessage("The setting ilp.materials.poll-after-seconds is empty"));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 86_400})
    void aPauseFromOneSecondToADayIsTaken(int seconds) {
        assertThat(new LibrarySettings(seconds).pollAfterSeconds()).isEqualTo(seconds);
    }

    @Test
    void withoutThePauseTheApplicationDoesNotStartAndTheSettingIsNamed() {
        assertThatThrownBy(() -> new LibrarySettings(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The setting ilp.materials.poll-after-seconds is empty");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 86_401, Integer.MIN_VALUE, Integer.MAX_VALUE})
    void aPauseThatCannotBeKeptIsRefusedWithoutItsValue(int seconds) {
        assertThatThrownBy(() -> new LibrarySettings(seconds))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The setting ilp.materials.poll-after-seconds must be from 1 to 86400");
    }
}
