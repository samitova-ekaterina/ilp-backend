package io.github.samitovaekaterina.ilp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MockMvc;

class NoAddressIsOpenByAccidentIT extends IntegrationTestBase {

    private static final int NOT_SIGNED_IN = 401;

    // Without TRACE: Spring Security rejects it before any rule is applied.
    private static final List<HttpMethod> EVERY_METHOD = List.of(
            HttpMethod.GET,
            HttpMethod.HEAD,
            HttpMethod.POST,
            HttpMethod.PUT,
            HttpMethod.PATCH,
            HttpMethod.DELETE,
            HttpMethod.OPTIONS);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApplicationContext context;

    @Test
    void everyAddressOutsideTheOpenListRequiresSignIn() {
        List<Address> addresses = everyAddressOfTheApplication();

        // The list must really be the list of the application, or the check below would check nothing.
        assertThat(addresses)
                .contains(
                        new Address(HttpMethod.GET, "/api/v1/languages"),
                        new Address(HttpMethod.GET, "/api/v1/countries"),
                        new Address(HttpMethod.GET, "/api/v1/policy-versions/current"),
                        new Address(HttpMethod.POST, "/api/v1/users"),
                        new Address(HttpMethod.POST, "/api/v1/sessions"),
                        new Address(HttpMethod.DELETE, "/api/v1/sessions/current"),
                        new Address(HttpMethod.GET, "/api/v1/users/me"),
                        new Address(HttpMethod.GET, "/api/v1/users"),
                        new Address(HttpMethod.POST, "/api/v1/email-confirmations"),
                        new Address(HttpMethod.POST, "/api/v1/email-confirmation-letters"),
                        new Address(HttpMethod.POST, "/api/v1/password-reset-letters"),
                        new Address(HttpMethod.POST, "/api/v1/password-resets"),
                        new Address(HttpMethod.GET, "/actuator/info"),
                        // Spring MVC answers methods the code does not name, so every method must be in the list.
                        new Address(HttpMethod.HEAD, "/api/v1/languages"),
                        new Address(HttpMethod.POST, "/error"));
        assertThat(openByAccident(addresses, this::statusWithoutSignIn)).isEmpty();
    }

    @Test
    void theCheckNamesAnAddressThatAnswersWithoutSignIn() {
        Address forgotten = new Address(HttpMethod.GET, "/api/v1/forgotten");
        Address closed = new Address(HttpMethod.GET, "/api/v1/closed");

        List<Address> found =
                openByAccident(List.of(forgotten, closed), address -> address.equals(forgotten) ? 200 : NOT_SIGNED_IN);

        assertThat(found).containsExactly(forgotten);
    }

    @Test
    void theCheckNamesAnOpenAddressUsedWithAnotherMethod() {
        Address changingLanguages = new Address(HttpMethod.POST, "/api/v1/languages");

        assertThat(openByAccident(List.of(changingLanguages), address -> 200)).containsExactly(changingLanguages);
    }

    @Test
    void theCheckAcceptsTheAddressesMeantToBeOpen() {
        List<Address> meantToBeOpen = List.of(
                new Address(HttpMethod.GET, "/api/v1/languages"),
                new Address(HttpMethod.GET, "/api/v1/countries"),
                new Address(HttpMethod.GET, "/api/v1/policy-versions/current"),
                new Address(HttpMethod.POST, "/api/v1/users"),
                new Address(HttpMethod.POST, "/api/v1/sessions"),
                new Address(HttpMethod.POST, "/api/v1/email-confirmations"),
                new Address(HttpMethod.POST, "/api/v1/password-reset-letters"),
                new Address(HttpMethod.POST, "/api/v1/password-resets"),
                new Address(HttpMethod.GET, "/actuator/health"),
                new Address(HttpMethod.GET, "/actuator/health/x"),
                new Address(HttpMethod.GET, "/actuator/info"),
                new Address(HttpMethod.GET, "/v3/api-docs"),
                new Address(HttpMethod.GET, "/v3/api-docs/x"),
                new Address(HttpMethod.GET, "/swagger-ui.html"),
                new Address(HttpMethod.GET, "/swagger-ui/x"));

        assertThat(openByAccident(meantToBeOpen, address -> 200)).isEmpty();
    }

    // Written here a second time on purpose, apart from the security settings: opening an address takes two edits.
    private static boolean meantToBeOpen(Address address) {
        String path = address.path();
        if (address.method().equals(HttpMethod.POST)) {
            return path.equals("/api/v1/users")
                    || path.equals("/api/v1/sessions")
                    || path.equals("/api/v1/email-confirmations")
                    || path.equals("/api/v1/password-reset-letters")
                    || path.equals("/api/v1/password-resets");
        }
        return address.method().equals(HttpMethod.GET)
                && (path.equals("/api/v1/languages")
                        || path.equals("/api/v1/countries")
                        || path.equals("/api/v1/policy-versions/current")
                        || path.equals("/actuator/health")
                        || path.startsWith("/actuator/health/")
                        || path.equals("/actuator/info")
                        || path.equals("/v3/api-docs")
                        || path.startsWith("/v3/api-docs/")
                        || path.equals("/swagger-ui.html")
                        || path.startsWith("/swagger-ui/"));
    }

    private static List<Address> openByAccident(List<Address> addresses, ToIntFunction<Address> statusWithoutSignIn) {
        return addresses.stream()
                .filter(address -> !meantToBeOpen(address))
                .filter(address -> statusWithoutSignIn.applyAsInt(address) != NOT_SIGNED_IN)
                .toList();
    }

    private int statusWithoutSignIn(Address address) {
        try {
            // The anti-forgery token is sent, so that a refusal can only mean "not signed in".
            return mockMvc.perform(request(address.method(), address.path()).with(AntiForgery.token()))
                    .andReturn()
                    .getResponse()
                    .getStatus();
        } catch (Exception e) {
            throw new IllegalStateException("The request to " + address + " failed", e);
        }
    }

    private List<Address> everyAddressOfTheApplication() {
        List<Address> addresses = new ArrayList<>();
        for (String path : MappedPaths.of(context)) {
            for (HttpMethod method : EVERY_METHOD) {
                addresses.add(new Address(method, path));
            }
        }
        return addresses;
    }

    private record Address(HttpMethod method, String path) {}
}
