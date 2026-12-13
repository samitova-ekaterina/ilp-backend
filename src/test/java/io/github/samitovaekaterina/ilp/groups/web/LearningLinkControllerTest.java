package io.github.samitovaekaterina.ilp.groups.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.groups.TestGroups;
import io.github.samitovaekaterina.ilp.groups.model.LearningLink;
import io.github.samitovaekaterina.ilp.groups.model.StudyGroup;
import io.github.samitovaekaterina.ilp.users.TestRegistration;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

class LearningLinkControllerTest {

    private static final long ANNA = TestRegistration.ID_OF_THE_OWNER;

    private static final long BORIS = TestRegistration.ID_OF_ANOTHER_ACCOUNT;

    private final TestGroups groups = new TestGroups();

    private final LearningLinkController controller = new LearningLinkController(groups.learningLinks());

    @Test
    void theOpenLinksOfThePersonAreAnsweredWithTheirTeachersAndGroups() {
        groups.registration.anotherAccount("boris@example.com").changeDisplayName("Boris");
        StudyGroup group = groups.groupOf(BORIS, "BBBBBBBBBB", "Tuesday evening", TestRegistration.NOW);
        LearningLink link = groups.linkOf(ANNA, BORIS, "EEEEEEEEEE", null);
        groups.membershipOf(link, group);

        assertThat(controller.ownLinks(signedIn()))
                .containsExactly(new LearningLinkResponse(
                        "EEEEEEEEEE",
                        "with_teacher",
                        "en",
                        "Boris",
                        link.getStartedAt(),
                        List.of(new LinkGroupResponse("BBBBBBBBBB", "Tuesday evening"))));
    }

    private static Authentication signedIn() {
        SignedInUser user = new SignedInUser(ANNA, "anna@example.com", Set.of(Role.LEARNER));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
