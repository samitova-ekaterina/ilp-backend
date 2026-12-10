package io.github.samitovaekaterina.ilp.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

class SignedInUserTest {

    private final SignedInUser user = new SignedInUser(42L, "anna@example.com", Set.of(Role.LEARNER, Role.TEACHER));

    @Test
    void theNameTheSessionsAreFiledUnderIsTheNumberOfTheUser() {
        assertThat(user.getName()).isEqualTo("42");
    }

    @Test
    void everyRoleBecomesARightSpringSecurityUnderstands() {
        assertThat(user.authorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_TEACHER", "ROLE_LEARNER");
    }

    @Test
    void theSignedInUserOfARequestIsTheOneTheSignInHasRemembered() {
        Authentication remembered = UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());

        assertThat(SignedInUser.from(remembered)).isSameAs(user);
    }

    @Test
    void springSecurityKeepsTheUserAsSignedInWithTheRolesAsRightsAndWithoutAPassword() {
        Authentication kept = user.toAuthentication();

        assertThat(kept.getPrincipal()).isSameAs(user);
        assertThat(kept.isAuthenticated()).isTrue();
        assertThat(kept.getCredentials()).isNull();
        assertThat(kept.getName()).isEqualTo("42");
        assertThat(kept.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_TEACHER", "ROLE_LEARNER");
    }

    @Test
    void theTextForTheLogHasNoEmail() {
        assertThat(user.toString()).contains("42").doesNotContain("anna@example.com");
    }
}
