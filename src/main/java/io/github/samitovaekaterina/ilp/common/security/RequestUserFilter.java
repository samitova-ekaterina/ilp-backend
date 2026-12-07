package io.github.samitovaekaterina.ilp.common.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Notes for the request line of the log who the request has come from, or who it has signed in. */
final class RequestUserFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // Asked before the request is handled: a sign-out ends the session, and afterwards nobody is signed in.
        note(request);
        try {
            chain.doFilter(request, response);
        } finally {
            // Asked again afterwards: a sign-in and a registration make the user known only now.
            note(request);
        }
    }

    private static void note(HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (request.getAttribute(SignedInUser.REQUEST_ATTRIBUTE) == null
                && authentication != null
                && authentication.getPrincipal() instanceof SignedInUser user) {
            request.setAttribute(SignedInUser.REQUEST_ATTRIBUTE, user.id());
        }
    }
}
