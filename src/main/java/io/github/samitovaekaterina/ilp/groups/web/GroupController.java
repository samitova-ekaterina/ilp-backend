package io.github.samitovaekaterina.ilp.groups.web;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.security.SessionSignIn;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.groups.service.CurrentInvitation;
import io.github.samitovaekaterina.ilp.groups.service.OwnGroup;
import io.github.samitovaekaterina.ilp.groups.service.TeacherGroups;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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

    static final String GROUP = "The short value that stands for the group in addresses.";

    private static final String MEMBER = "The short value of the learning link from the list of members.";

    private final TeacherGroups teacherGroups;

    private final SessionSignIn sessionSignIn;

    public GroupController(TeacherGroups teacherGroups, SessionSignIn sessionSignIn) {
        this.teacherGroups = teacherGroups;
        this.sessionSignIn = sessionSignIn;
    }

    // The annotation tells the API description the code of the answer; the answer itself is built below.
    @PostMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @ApiResponse(responseCode = "201", description = "The group is created with its invitation.")
    @Refuses({ErrorCode.BAD_REQUEST})
    @Operation(
            summary = "Create a group",
            description = "Creates a group of the signed-in teacher with its first invitation. The invitation works "
                    + "for the time set on the server. A name sent in the form is saved to the account. Only teachers "
                    + "may use it.")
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
    @ApiResponse(responseCode = "200", description = "The list of the teacher's groups.")
    @Refuses({})
    @Operation(
            summary = "Show my groups",
            description = "Returns the groups of the signed-in teacher, the oldest first, all in one answer without "
                    + "pages. Only teachers may use it.")
    public List<GroupInListResponse> ownGroups(Authentication authentication) {
        return teacherGroups.ownGroups(SignedInUser.from(authentication).id()).stream()
                .map(GroupInListResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    @ApiResponse(responseCode = "200", description = "The group with its invitation and members.")
    @Refuses({ErrorCode.NOT_FOUND})
    @Operation(
            summary = "Show a group",
            description = "Returns a group of the signed-in teacher with its invitation and members. Only the "
                    + "teacher's own groups are found. Only teachers may use it.")
    public GroupResponse ownGroup(
            @Parameter(description = GROUP) @PathVariable String id, Authentication authentication) {
        return GroupResponse.from(
                teacherGroups.ownGroup(SignedInUser.from(authentication).id(), id));
    }

    @PatchMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "The group has the new name.")
    @Refuses({ErrorCode.BAD_REQUEST, ErrorCode.NOT_FOUND})
    @Operation(
            summary = "Rename a group",
            description = "Gives the group a new name. Only the teacher's own groups are found. Only teachers "
                    + "may use it.")
    public void rename(
            @Parameter(description = GROUP) @PathVariable String id,
            @RequestBody GroupNameChangeRequest body,
            Authentication authentication) {
        teacherGroups.rename(SignedInUser.from(authentication).id(), id, body.name());
    }

    // As at the creation of a group: the annotation is for the API description.
    @PostMapping(path = "/{id}/invitations", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @ApiResponse(
            responseCode = "201",
            description = "The new invitation with its code and the moment it stops working.")
    @Refuses({ErrorCode.NOT_FOUND})
    @Operation(
            summary = "Renew the invitation",
            description = "Gives the group a new invitation code and revokes the earlier one at once. The new code "
                    + "works for the time set on the server. Only the teacher's own groups are found. Only teachers "
                    + "may use it.")
    public ResponseEntity<InvitationResponse> renewInvitation(
            @Parameter(description = GROUP) @PathVariable String id, Authentication authentication) {
        CurrentInvitation invitation =
                teacherGroups.renewInvitation(SignedInUser.from(authentication).id(), id);
        return ResponseEntity.created(URI.create(ADDRESS + "/" + id + "/invitations/current"))
                .body(InvitationResponse.from(invitation));
    }

    @DeleteMapping("/{id}/invitations/current")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "The invitation is revoked.")
    @Refuses({ErrorCode.NOT_FOUND})
    @Operation(
            summary = "Revoke the invitation",
            description = "Stops the invitation code of the group from working. When the invitation is revoked "
                    + "already, nothing changes and the answer is the same. Only the teacher's own groups are found. "
                    + "Only teachers may use it.")
    public void revokeInvitation(
            @Parameter(description = GROUP) @PathVariable String id, Authentication authentication) {
        teacherGroups.revokeInvitation(SignedInUser.from(authentication).id(), id);
    }

    @DeleteMapping("/{id}/members/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "The learner is out of the group.")
    @Refuses({ErrorCode.NOT_FOUND})
    @Operation(
            summary = "Remove a learner from a group",
            description = "Takes the learner out of the group. When it was the last group of the teacher in this "
                    + "language for that learner, the learning link ends. Only the teacher's own groups are found. "
                    + "Only teachers may use it.")
    public void removeMember(
            @Parameter(description = GROUP) @PathVariable String id,
            @Parameter(description = MEMBER) @PathVariable String memberId,
            Authentication authentication) {
        teacherGroups.removeMember(SignedInUser.from(authentication).id(), id, memberId);
    }
}
