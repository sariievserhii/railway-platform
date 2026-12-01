package com.railway.support.jpa;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class OpenInViewGuardTest {

    private static OpenInViewGuard guardWith(String value) {
        MockEnvironment env = new MockEnvironment();
        if (value != null) {
            env.setProperty(OpenInViewGuard.PROPERTY, value);
        }
        return new OpenInViewGuard(env);
    }

    @Test
    void startsWhenOpenInViewIsOff() {
        assertThatCode(() -> guardWith("false").afterPropertiesSet()).doesNotThrowAnyException();
    }

    @Test
    void refusesToStartWhenSomeEnvironmentTurnsItOn() {
        assertThatThrownBy(() -> guardWith("true").afterPropertiesSet())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("spring.jpa.open-in-view must be false")
                .hasMessageContaining("it is true");
    }

    /** Spring Boot's default is true, so forgetting the setting must not slip through either. */
    @Test
    void refusesToStartWhenTheSettingIsMissing() {
        assertThatThrownBy(() -> guardWith(null).afterPropertiesSet())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("unset");
    }
}
