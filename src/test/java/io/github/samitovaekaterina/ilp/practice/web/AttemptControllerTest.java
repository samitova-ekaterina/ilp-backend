package io.github.samitovaekaterina.ilp.practice.web;

import static io.github.samitovaekaterina.ilp.practice.service.TestPractice.GAP;
import static io.github.samitovaekaterina.ilp.practice.service.TestPractice.LEARNER;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.practice.service.TestPractice;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;

class AttemptControllerTest {

    private static final Authentication ANNA =
            new SignedInUser(LEARNER, "anna@example.com", Set.of(Role.LEARNER)).toAuthentication();

    private final TestPractice practice = new TestPractice();

    private final AttemptController controller = new AttemptController(practice.attempts());

    @Test
    void aNewAttemptIsAnsweredWithTheAddressOfTheOpenOne() {
        practice.tasks.put(1L, GAP);

        ResponseEntity<AttemptResponse> answer = controller.start(ANNA);

        assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(answer.getHeaders().getLocation()).hasToString("/api/v1/attempts/current");
        assertThat(answer.getBody()).isEqualTo(controller.current(ANNA));
        assertThat(answer.getBody().id()).isEqualTo(practice.issues.getFirst().getPublicCode());
    }

    @Test
    void withoutATaskTheAnswerIsEmpty() {
        ResponseEntity<AttemptResponse> answer = controller.start(ANNA);

        assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(answer.getBody()).isNull();
    }
}
