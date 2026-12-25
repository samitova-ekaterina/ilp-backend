package io.github.samitovaekaterina.ilp.groups.web;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.security.SessionSignIn;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.groups.service.GroupJoining;
import io.github.samitovaekaterina.ilp.groups.service.LearningLinks;
import io.github.samitovaekaterina.ilp.groups.service.Membership;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Joining a group by the code of its invitation, and leaving it. */
@RestController
@Tag(name = "Joining a group")
public class JoiningController {

    private static final String PREVIEWS = "/api/v1/invitation-previews";

    private static final String MEMBERSHIPS = "/api/v1/memberships";

    private final GroupJoining groupJoining;

    private final LearningLinks learningLinks;

    private final SessionSignIn sessionSignIn;

    public JoiningController(GroupJoining groupJoining, LearningLinks learningLinks, SessionSignIn sessionSignIn) {
        this.groupJoining = groupJoining;
        this.learningLinks = learningLinks;
        this.sessionSignIn = sessionSignIn;
    }

    // A POST, though it only reads: the code must not stand in an address, which logs and browsers keep.
    @PostMapping(path = PREVIEWS, produces = MediaType.APPLICATION_JSON_VALUE)
    @ApiResponse(responseCode = "200", description = "The group of the invitation with its teacher and language.")
    @Refuses({
        ErrorCode.BAD_REQUEST,
        ErrorCode.INVITATION_EXPIRED,
        ErrorCode.INVITATION_REVOKED,
        ErrorCode.OWN_GROUP,
        ErrorCode.TOO_MANY_ATTEMPTS
    })
    @Operation(
            summary = "Show an invitation",
            description = "Returns the group, its teacher and its language by the code of an invitation, before "
                    + "joining.")
    public InvitationPreviewResponse preview(
            @RequestBody InvitationPreviewRequest body, Authentication authentication) {
        return InvitationPreviewResponse.from(groupJoining.preview(SignedInUser.from(authentication), body.code()));
    }

    @PostMapping(path = MEMBERSHIPS, produces = MediaType.APPLICATION_JSON_VALUE)
    @ApiResponse(responseCode = "201", description = "The user has joined the group.")
    @ApiResponse(responseCode = "200", description = "The user is in the group already.")
    @Refuses({
        ErrorCode.BAD_REQUEST,
        ErrorCode.INVITATION_EXPIRED,
        ErrorCode.INVITATION_REVOKED,
        ErrorCode.OWN_GROUP,
        ErrorCode.TOO_MANY_ATTEMPTS
    })
    @Operation(
            summary = "Join a group",
            description = "Joins the group of the invitation and makes the user a learner. A user who comes back to "
                    + "the teacher goes on with the same learning link. This session gets the role at once, and the "
                    + "other sessions at their next request. A name sent in the form is saved to the account.")
    public ResponseEntity<MembershipResponse> join(
            @RequestBody MembershipRequest body,
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response) {
        Membership membership = groupJoining.join(
                SignedInUser.from(authentication), sessionSignIn.sessionOf(request), body.code(), body.displayName());
        // The session of this request gets the role of a learner at once, the other sessions got it in the service.
        if (membership.newLearner() != null) {
            sessionSignIn.refresh(membership.newLearner(), request, response);
        }
        MembershipResponse answer = MembershipResponse.from(membership);
        if (!membership.created()) {
            return ResponseEntity.ok(answer);
        }
        return ResponseEntity.created(URI.create(GroupController.ADDRESS + "/" + membership.groupId() + "/membership"))
                .body(answer);
    }

    @DeleteMapping(GroupController.ADDRESS + "/{id}/membership")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "The user is out of the group.")
    @Refuses({ErrorCode.NOT_FOUND})
    @Operation(
            summary = "Leave a group",
            description = "Takes the signed-in user out of the group. When it was the last group of the teacher in "
                    + "this language, the learning link ends. The work done in it stays. Only a group the user is in "
                    + "is found.")
    public void leave(
            @Parameter(description = GroupController.GROUP) @PathVariable String id, Authentication authentication) {
        learningLinks.leave(SignedInUser.from(authentication).id(), id);
    }
}
