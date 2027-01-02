package io.github.samitovaekaterina.ilp.common.security;

import jakarta.servlet.DispatcherType;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.savedrequest.NullRequestCache;

/**
 * The rules of access: open addresses, addresses for one role only, the check of sessions, the refusal of forged
 * requests.
 */
@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(SessionSettings.class)
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            RefusalHandler refusals,
            SessionSettings session,
            Clock clock,
            AccountsOfSessions accountsOfSessions,
            Environment environment,
            CsrfTokenRepository antiForgeryTokens)
            throws Exception {
        boolean developerComputer = environment.acceptsProfiles(Profiles.of(OpenAddresses.DEVELOPER_PROFILE));
        http.authorizeHttpRequests(requests -> {
                    // The error page of the server itself: closed, it would turn every such error into 401.
                    requests.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
                    for (OpenAddresses.Address address : OpenAddresses.on(developerComputer)) {
                        requests.requestMatchers(address.method(), address.pattern())
                                .permitAll();
                    }
                    for (String path : TeacherAddresses.paths()) {
                        requests.requestMatchers(path).hasRole(Role.TEACHER.name());
                    }
                    for (String path : LearnerAddresses.paths()) {
                        requests.requestMatchers(path).hasRole(Role.LEARNER.name());
                    }
                    requests.anyRequest().authenticated();
                })
                .csrf(csrf ->
                        csrf.csrfTokenRepository(antiForgeryTokens).csrfTokenRequestHandler(new AntiForgeryHeader()))
                .addFilterBefore(
                        new SessionLifetimeFilter(session.sessionLifetime(), clock), SecurityContextHolderFilter.class)
                // Right after the filter that makes the signed-in user known: a session of old sign-in data ends here.
                .addFilterAfter(new SessionCheckFilter(accountsOfSessions), SecurityContextHolderFilter.class)
                // Before every filter that may end the request: the request line of the log names the user anyway.
                .addFilterAfter(new RequestUserFilter(), SessionCheckFilter.class)
                .exceptionHandling(
                        handling -> handling.authenticationEntryPoint(refusals).accessDeniedHandler(refusals))
                // By default a refused request is remembered in a session: every refusal would create one.
                .requestCache(cache -> cache.requestCache(new NullRequestCache()))
                // The ready sign-out would add an address with an answer of its own; ours comes with the sign-in.
                .logout(AbstractHttpConfigurer::disable);
        return http.build();
    }

    // A bean, not a private object of the filters: the sign-in of the application drops the old token through it.
    @Bean
    @SuppressWarnings("java:S3330")
    CookieCsrfTokenRepository csrfTokenRepository(
            @Value("${server.servlet.session.cookie.secure}") boolean secureCookies) {
        // The front end has to read this cookie, so scripts of the page may see it, unlike the session cookie.
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieCustomizer(cookie -> cookie.secure(secureCookies).sameSite("Strict"));
        return repository;
    }
}
