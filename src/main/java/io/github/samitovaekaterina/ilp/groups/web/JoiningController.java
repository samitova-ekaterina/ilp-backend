package io.github.samitovaekaterina.ilp.groups.web;

import io.github.samitovaekaterina.ilp.common.security.SessionSignIn;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.groups.service.GroupJoining;
import io.github.samitovaekaterina.ilp.groups.service.Membership;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Joining a group by the code of its invitation. */
@RestController
@Tag(name = "Joining a group")
public class JoiningController {

    private static final String PREVIEWS = "/api/v1/invitation-previews";

    private static final String MEMBERSHIPS = "/api/v1/memberships";

    private final GroupJoining groupJoining;

    private final SessionSignIn sessionSignIn;

    public JoiningController(GroupJoining groupJoining, SessionSignIn sessionSignIn) {
        this.groupJoining = groupJoining;
        this.sessionSignIn = sessionSignIn;
    }

    // A POST, though it only reads: the code must not stand in an address, which logs and browsers keep.
    @PostMapping(PREVIEWS)
    @Operation(
            summary = "Show an invitation",
            description = "The group, its teacher and its language, by the code of the invitation, before joining. "
                    + "Every request with a code is counted: codes in a row without joining bring a pause, answered "
                    + "429. A code of no invitation is the reason unknown of the field code; the teacher of the group "
                    + "is answered 409 invitation.own-group, a revoked invitation 409 invitation.revoked and one whose "
                    + "time has passed 409 invitation.expired.")
    public InvitationPreviewResponse preview(
            @RequestBody InvitationPreviewRequest body, Authentication authentication) {
        return InvitationPreviewResponse.from(groupJoining.preview(SignedInUser.from(authentication), body.code()));
    }

    @PostMapping(MEMBERSHIPS)
    @ApiResponse(responseCode = "201", description = "The person has joined the group.")
    @ApiResponse(responseCode = "200", description = "The person is in the group already; nothing has changed.")
    @Operation(
            summary = "Join a group",
            description = "Joins the group of the invitation: a person who comes back to the teacher goes on with "
                    + "the same learning link, and the time away is kept as a break. The person learns from now on, "
                    + "in this session at once and in the other sessions from their next request. While the account "
                    + "has no name the form must bring one, and a name sent is saved to the account. The refusals of "
                    + "the code are the ones of showing an invitation; joining clears the count of codes and is "
                    + "written to the event log.")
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
}
