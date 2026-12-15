package io.github.samitovaekaterina.ilp.groups.web;

import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.groups.service.LearningLinks;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The learning links of the signed-in user. */
@RestController
@Tag(name = "Learning links")
public class LearningLinkController {

    private final LearningLinks learningLinks;

    public LearningLinkController(LearningLinks learningLinks) {
        this.learningLinks = learningLinks;
    }

    @GetMapping("/api/v1/learning-links")
    @Refuses({})
    @Operation(
            summary = "Show my learning links",
            description = "The open learning links in which the signed-in person learns, the oldest first, each with "
                    + "its teacher and the groups it is in now; links that have ended are not shown.")
    public List<LearningLinkResponse> ownLinks(Authentication authentication) {
        return learningLinks.ownLinks(SignedInUser.from(authentication).id()).stream()
                .map(LearningLinkResponse::from)
                .toList();
    }
}
