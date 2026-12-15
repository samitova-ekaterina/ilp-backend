package io.github.samitovaekaterina.ilp.groups.web;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.security.SessionSignIn;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.groups.service.CurrentInvitation;
import io.github.samitovaekaterina.ilp.groups.service.OwnGroup;
import io.github.samitovaekaterina.ilp.groups.service.TeacherGroups;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The groups of a teacher and the codes learners join them by. */
@RestController
@Tag(name = "Groups")
@RequestMapping(GroupController.ADDRESS)
public class GroupController {

    static final String ADDRESS = "/api/v1/groups";

    private final TeacherGroups teacherGroups;

    private final SessionSignIn sessionSignIn;

    public GroupController(TeacherGroups teacherGroups, SessionSignIn sessionSignIn) {
        this.teacherGroups = teacherGroups;
        this.sessionSignIn = sessionSignIn;
    }

    // The annotation tells the API description the code of the answer; the answer itself is built below.
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Refuses({ErrorCode.BAD_REQUEST})
    @Operation(
            summary = "Create a group",
            description = "Creates a group of the signed-in teacher with its first invitation, which works for the "
                    + "time set on the server; while the account has no name the form must bring one, and a name "
                    + "sent is saved to the account. Every fault of the form is answered at once with the reason of "
                    + "its field, and the creation is written to the event log.")
    public ResponseEntity<GroupResponse> create(
            @RequestBody GroupCreationRequest body, Authentication authentication, HttpServletRequest request) {
        OwnGroup group = teacherGroups.create(
                SignedInUser.from(authentication).id(),
                sessionSignIn.sessionOf(request),
                body.name(),
                body.studyLanguage(),
                body.displayName());
        return ResponseEntity.created(URI.create(ADDRESS + "/" + group.id())).body(GroupResponse.from(group));
    }

    @GetMapping
    @Refuses({})
    @Operation(
            summary = "Show my groups",
            description = "The groups of the signed-in teacher, the oldest first, all in one answer without pages.")
    public List<GroupInListResponse> ownGroups(Authentication authentication) {
        return teacherGroups.ownGroups(SignedInUser.from(authentication).id()).stream()
                .map(GroupInListResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    @Refuses({ErrorCode.NOT_FOUND})
    @Operation(
            summary = "Show a group",
            description = "A group of the signed-in teacher with its invitation, also one whose time has passed; a "
                    + "revoked invitation is null. A group of another teacher is answered 404 common.not-found like "
                    + "one that does not exist, and the attempt is written to the event log.")
    public GroupResponse ownGroup(@PathVariable String id, Authentication authentication) {
        return GroupResponse.from(
                teacherGroups.ownGroup(SignedInUser.from(authentication).id(), id));
    }

    @PatchMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Refuses({ErrorCode.BAD_REQUEST, ErrorCode.NOT_FOUND})
    @Operation(
            summary = "Rename a group",
            description = "The name is required: not empty and at most 100 characters, otherwise the answer names the "
                    + "reason of the field name. A group of another teacher is answered 404 common.not-found like one "
                    + "that does not exist, and the attempt is written to the event log.")
    public void rename(
            @PathVariable String id, @RequestBody GroupNameChangeRequest body, Authentication authentication) {
        teacherGroups.rename(SignedInUser.from(authentication).id(), id, body.name());
    }

    // As at the creation of a group: the annotation is for the API description.
    @PostMapping("/{id}/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    @Refuses({ErrorCode.NOT_FOUND})
    @Operation(
            summary = "Renew the invitation",
            description = "Revokes the invitation the group has and gives the group a new code, which works for the "
                    + "time set on the server; the earlier code stops working at once. A group of another teacher is "
                    + "answered 404 common.not-found like one that does not exist, and the attempt is written to the "
                    + "event log.")
    public ResponseEntity<InvitationResponse> renewInvitation(@PathVariable String id, Authentication authentication) {
        CurrentInvitation invitation =
                teacherGroups.renewInvitation(SignedInUser.from(authentication).id(), id);
        return ResponseEntity.created(URI.create(ADDRESS + "/" + id + "/invitations/current"))
                .body(InvitationResponse.from(invitation));
    }

    @DeleteMapping("/{id}/invitations/current")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Refuses({ErrorCode.NOT_FOUND})
    @Operation(
            summary = "Revoke the invitation",
            description = "The code of the group stops working; when the invitation is revoked already, nothing "
                    + "changes and the answer is the same. A group of another teacher is answered 404 "
                    + "common.not-found like one that does not exist, and the attempt is written to the event log.")
    public void revokeInvitation(@PathVariable String id, Authentication authentication) {
        teacherGroups.revokeInvitation(SignedInUser.from(authentication).id(), id);
    }

    @DeleteMapping("/{id}/members/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Refuses({ErrorCode.NOT_FOUND})
    @Operation(
            summary = "Remove a learner from a group",
            description = "The member is named by the short value of the learning link from the list of members. When "
                    + "it was the last group of the teacher in this language for that learner, the learning link ends. "
                    + "A learner who is not in the group is answered 404 common.not-found; a group of another teacher "
                    + "is answered the same, and the attempt is written to the event log.")
    public void removeMember(@PathVariable String id, @PathVariable String memberId, Authentication authentication) {
        teacherGroups.removeMember(SignedInUser.from(authentication).id(), id, memberId);
    }
}
