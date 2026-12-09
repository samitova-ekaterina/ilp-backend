package io.github.samitovaekaterina.ilp.common.security;

import java.io.Serializable;
import java.util.List;
import java.util.Set;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticatedPrincipal;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** What the server remembers about a signed-in user between requests: not the table class of the user. */
public record SignedInUser(Long id, String email, Set<Role> roles) implements AuthenticatedPrincipal, Serializable {

    /** Under this name a request carries the number of its user for the request line of the log. */
    public static final String REQUEST_ATTRIBUTE = "ilp.signed-in-user-id";

    public SignedInUser {
        roles = Set.copyOf(roles);
    }

    /** Who a request of a signed-in user comes from: what the sign-in has put into the session. */
    public static SignedInUser from(Authentication authentication) {
        return (SignedInUser) authentication.getPrincipal();
    }

    @Override
    public String getName() {
        return nameOf(id);
    }

    /** The name the session store files the sessions of a user under: the number of the user, not the e-mail. */
    public static String nameOf(Long id) {
        return String.valueOf(id);
    }

    /** The form in which Spring Security keeps a signed-in user: without a password, the roles as rights. */
    public Authentication toAuthentication() {
        return UsernamePasswordAuthenticationToken.authenticated(this, null, authorities());
    }

    public List<GrantedAuthority> authorities() {
        return roles.stream()
                .sorted()
                .<GrantedAuthority>map(role -> new SimpleGrantedAuthority(role.authority()))
                .toList();
    }

    // Without the e-mail: this text may reach the log.
    @Override
    public String toString() {
        return "SignedInUser[id=" + id + ", roles=" + roles + "]";
    }
}
