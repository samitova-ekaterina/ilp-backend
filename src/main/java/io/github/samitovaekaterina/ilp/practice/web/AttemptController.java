package io.github.samitovaekaterina.ilp.practice.web;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.practice.service.Attempts;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The tasks the signed-in user gets to answer, one at a time. */
@RestController
@Tag(name = "Practice")
@RequestMapping(AttemptController.ADDRESS)
public class AttemptController {

    static final String ADDRESS = "/api/v1/attempts";

    private static final String CURRENT = "/current";

    private final Attempts attempts;

    public AttemptController(Attempts attempts) {
        this.attempts = attempts;
    }

    @PostMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @ApiResponse(
            responseCode = "201",
            description = "The next task is given.",
            headers =
                    @Header(
                            name = HttpHeaders.LOCATION,
                            description = "The address of the open attempt.",
                            required = true,
                            schema = @Schema(type = "string", format = "uri-reference")))
    @ApiResponse(responseCode = "204", description = "No task is left.", content = @Content)
    @Refuses({ErrorCode.ATTEMPT_ALREADY_OPEN})
    @Operation(
            summary = "Get the next task",
            description = "Opens an attempt at the first task the user has not answered, in the own courses. The "
                    + "materials go by the time of the upload, the tasks as in the document. An open attempt whose "
                    + "task cannot be answered any more is closed first. Only learners may use it.")
    public ResponseEntity<AttemptResponse> start(Authentication authentication) {
        return attempts.start(SignedInUser.from(authentication).id())
                .map(attempt ->
                        ResponseEntity.created(URI.create(ADDRESS + CURRENT)).body(AttemptResponse.from(attempt)))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping(CURRENT)
    @ApiResponse(responseCode = "200", description = "The open attempt with its task.")
    @Refuses({ErrorCode.ATTEMPT_NOT_FOUND})
    @Operation(
            summary = "Show the open attempt",
            description = "Returns the task that waits for an answer and changes nothing. An attempt whose task "
                    + "cannot be answered any more is not found. If that is still so, the request for the next task "
                    + "closes it. Only learners may use it.")
    public AttemptResponse current(Authentication authentication) {
        return AttemptResponse.from(
                attempts.current(SignedInUser.from(authentication).id()));
    }
}
