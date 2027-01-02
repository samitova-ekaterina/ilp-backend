package io.github.samitovaekaterina.ilp.common.error;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

/** The errors and refusals of the API: status, permanent name for the front end and text for the user. */
public enum ErrorCode {
    BAD_REQUEST(HttpStatus.BAD_REQUEST, "common.bad-request", "The request cannot be processed as it was sent."),
    PASSWORD_PROTECTED(
            HttpStatus.BAD_REQUEST,
            "material.password-protected",
            "The file opens only with a password or a certificate."),
    EXTRACTION_NOT_ALLOWED(
            HttpStatus.BAD_REQUEST,
            "material.extraction-not-allowed",
            "The owner of the file does not allow taking its text."),
    TOO_MANY_PAGES(HttpStatus.BAD_REQUEST, "material.too-many-pages", "The file has more pages than allowed."),
    NO_TEXT_LAYER(HttpStatus.BAD_REQUEST, "material.no-text-layer", "The file has no text that can be read."),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "auth.unauthenticated", "Sign in to continue."),
    INVALID_CREDENTIALS(
            HttpStatus.UNAUTHORIZED, "auth.invalid-credentials", "The e-mail address or the password is wrong."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "auth.forbidden", "This action is not allowed for the account."),
    CSRF(HttpStatus.FORBIDDEN, "auth.csrf", "The request has no valid anti-forgery token."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "common.not-found", "The requested address does not exist."),
    MATERIAL_NOT_FOUND(HttpStatus.NOT_FOUND, "material.not-found", "The user has no such material."),
    EXERCISE_NOT_FOUND(
            HttpStatus.NOT_FOUND, "exercise.not-found", "The user has no such exercise, or it has no such task."),
    FLAG_NOT_FOUND(HttpStatus.NOT_FOUND, "flag.not-found", "The user has no such flag."),
    ATTEMPT_NOT_FOUND(HttpStatus.NOT_FOUND, "practice.attempt-not-found", "The user has no task to answer."),
    METHOD_NOT_ALLOWED(
            HttpStatus.METHOD_NOT_ALLOWED,
            "common.method-not-allowed",
            "The method is not supported for this address."),
    CONFLICT(HttpStatus.CONFLICT, "common.conflict", "The request contradicts the current state."),
    MATERIAL_NOT_PARSED(
            HttpStatus.CONFLICT,
            "material.not-parsed",
            "The material is not parsed, so there is nothing to check in it."),
    PLACES_NOT_CHECKED(
            HttpStatus.CONFLICT, "material.places-not-checked", "Some flagged places of the material are not checked."),
    NOTHING_TO_APPROVE(HttpStatus.CONFLICT, "material.nothing-to-approve", "No exercise is ready to approve."),
    EXERCISE_BODY_INVALID(
            HttpStatus.CONFLICT,
            "exercise.body-invalid",
            "Some exercises are damaged and cannot be approved, so none was approved."),
    FLAG_CLOSED(HttpStatus.CONFLICT, "flag.closed", "The flagged place is already checked."),
    FLAG_NOT_CONFIRMABLE(
            HttpStatus.CONFLICT, "flag.not-confirmable", "The flagged place cannot be confirmed as it is."),
    EXERCISE_NOT_CORRECTABLE(
            HttpStatus.CONFLICT,
            "exercise.not-correctable",
            "The answers of an exercise of this type cannot be corrected."),
    ATTEMPT_ALREADY_OPEN(
            HttpStatus.CONFLICT, "practice.attempt-already-open", "The user has a task that is not answered yet."),
    EMAIL_TAKEN(HttpStatus.CONFLICT, "user.email-taken", "An account with this e-mail address already exists."),
    EMAIL_ALREADY_CONFIRMED(
            HttpStatus.CONFLICT, "user.email-already-confirmed", "The e-mail address is already confirmed."),
    LINK_EXPIRED(HttpStatus.CONFLICT, "auth.link-expired", "The time of the link from the letter has passed."),
    LINK_USED(
            HttpStatus.CONFLICT,
            "auth.link-used",
            "The link from the letter was already used or a newer letter has replaced it."),
    INVITATION_EXPIRED(HttpStatus.CONFLICT, "invitation.expired", "The time of the invitation has passed."),
    INVITATION_REVOKED(HttpStatus.CONFLICT, "invitation.revoked", "The teacher has revoked the invitation."),
    OWN_GROUP(HttpStatus.CONFLICT, "invitation.own-group", "The teacher of the group cannot join it."),
    FILE_TOO_LARGE(
            HttpStatus.CONTENT_TOO_LARGE,
            "material.file-too-large",
            "The file, or the form it is sent in, is larger than allowed."),
    UNSUPPORTED_MEDIA_TYPE(
            HttpStatus.UNSUPPORTED_MEDIA_TYPE,
            "common.unsupported-media-type",
            "The type of the sent data is not supported."),
    UNREADABLE_FILE(
            HttpStatus.UNSUPPORTED_MEDIA_TYPE,
            "material.unreadable-file",
            "The file is not a PDF, is damaged or is too complex to read."),
    TOO_MANY_ATTEMPTS(
            HttpStatus.TOO_MANY_REQUESTS, "auth.too-many-attempts", "Too many attempts. Try again after a pause."),
    INTERNAL_ERROR(
            HttpStatus.INTERNAL_SERVER_ERROR, "common.internal-error", "An unexpected error occurred on the server.");

    private final HttpStatus status;

    private final String code;

    private final String detail;

    ErrorCode(HttpStatus status, String code, String detail) {
        this.status = status;
        this.code = code;
        this.detail = detail;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public String getDetail() {
        return detail;
    }

    // Any other 4xx counts as a bad request, any other 5xx as a server error.
    // When several names share a status, the one declared first is its general name.
    public static ErrorCode forStatus(HttpStatusCode status) {
        for (ErrorCode errorCode : values()) {
            if (errorCode.status.value() == status.value()) {
                return errorCode;
            }
        }
        return status.is5xxServerError() ? INTERNAL_ERROR : BAD_REQUEST;
    }
}
