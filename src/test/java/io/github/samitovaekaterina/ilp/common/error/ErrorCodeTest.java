package io.github.samitovaekaterina.ilp.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;

class ErrorCodeTest {

    @Test
    void knownStatusGivesItsOwnCode() {
        ErrorCode code = ErrorCode.forStatus(HttpStatus.NOT_FOUND);

        assertThat(code).isEqualTo(ErrorCode.NOT_FOUND);
    }

    @Test
    void aStatusWithSeveralNamesGivesItsGeneralName() {
        assertThat(ErrorCode.forStatus(HttpStatus.FORBIDDEN)).isEqualTo(ErrorCode.FORBIDDEN);
        assertThat(ErrorCode.forStatus(HttpStatus.CONFLICT)).isEqualTo(ErrorCode.CONFLICT);
    }

    @Test
    void theRefusalsOfSignInAndAccessHaveTheirOwnNames() {
        assertThat(ErrorCode.UNAUTHENTICATED.getCode()).isEqualTo("auth.unauthenticated");
        assertThat(ErrorCode.UNAUTHENTICATED.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(ErrorCode.FORBIDDEN.getCode()).isEqualTo("auth.forbidden");
        assertThat(ErrorCode.CSRF.getCode()).isEqualTo("auth.csrf");
        assertThat(ErrorCode.CSRF.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void aSignInThatDoesNotFitHasANameOfItsOwnAndNotSignedInStaysTheGeneralNameOfItsStatus() {
        assertThat(ErrorCode.INVALID_CREDENTIALS.getCode()).isEqualTo("auth.invalid-credentials");
        assertThat(ErrorCode.INVALID_CREDENTIALS.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(ErrorCode.forStatus(HttpStatus.UNAUTHORIZED)).isEqualTo(ErrorCode.UNAUTHENTICATED);
    }

    @Test
    void aTakenAddressAndTooManyAttemptsHaveTheirOwnNames() {
        assertThat(ErrorCode.EMAIL_TAKEN.getCode()).isEqualTo("user.email-taken");
        assertThat(ErrorCode.EMAIL_TAKEN.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(ErrorCode.TOO_MANY_ATTEMPTS.getCode()).isEqualTo("auth.too-many-attempts");
        assertThat(ErrorCode.TOO_MANY_ATTEMPTS.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void theRefusalsOfALinkFromALetterHaveTheirOwnNamesAndConflictStaysTheGeneralNameOfItsStatus() {
        assertThat(ErrorCode.LINK_EXPIRED.getCode()).isEqualTo("auth.link-expired");
        assertThat(ErrorCode.LINK_EXPIRED.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(ErrorCode.LINK_USED.getCode()).isEqualTo("auth.link-used");
        assertThat(ErrorCode.LINK_USED.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(ErrorCode.EMAIL_ALREADY_CONFIRMED.getCode()).isEqualTo("user.email-already-confirmed");
        assertThat(ErrorCode.EMAIL_ALREADY_CONFIRMED.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(ErrorCode.forStatus(HttpStatus.CONFLICT)).isEqualTo(ErrorCode.CONFLICT);
    }

    @Test
    void theRefusalsOfAnInvitationHaveTheirOwnNames() {
        assertThat(ErrorCode.INVITATION_EXPIRED.getCode()).isEqualTo("invitation.expired");
        assertThat(ErrorCode.INVITATION_EXPIRED.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(ErrorCode.INVITATION_REVOKED.getCode()).isEqualTo("invitation.revoked");
        assertThat(ErrorCode.INVITATION_REVOKED.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(ErrorCode.OWN_GROUP.getCode()).isEqualTo("invitation.own-group");
        assertThat(ErrorCode.OWN_GROUP.getStatus()).isEqualTo(HttpStatus.CONFLICT);
    }

    @ParameterizedTest
    @CsvSource({
        "FILE_TOO_LARGE, 413, material.file-too-large",
        "UNREADABLE_FILE, 415, material.unreadable-file",
        "PASSWORD_PROTECTED, 400, material.password-protected",
        "EXTRACTION_NOT_ALLOWED, 400, material.extraction-not-allowed",
        "TOO_MANY_PAGES, 400, material.too-many-pages",
        "NO_TEXT_LAYER, 400, material.no-text-layer"
    })
    void theRefusalsOfAnUploadedFileHaveTheirOwnNames(ErrorCode refusal, int status, String name) {
        assertThat(refusal.getStatus().value()).isEqualTo(status);
        assertThat(refusal.getCode()).isEqualTo(name);
    }

    @Test
    void theGeneralNamesOfTheStatusesOfAnUploadStayTheSame() {
        assertThat(ErrorCode.forStatus(HttpStatus.BAD_REQUEST)).isEqualTo(ErrorCode.BAD_REQUEST);
        assertThat(ErrorCode.forStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE)).isEqualTo(ErrorCode.UNSUPPORTED_MEDIA_TYPE);
    }

    @Test
    void otherClientErrorCountsAsBadRequest() {
        ErrorCode code = ErrorCode.forStatus(HttpStatus.NOT_ACCEPTABLE);

        assertThat(code).isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    void otherServerErrorCountsAsInternalError() {
        ErrorCode code = ErrorCode.forStatus(HttpStatus.SERVICE_UNAVAILABLE);

        assertThat(code).isEqualTo(ErrorCode.INTERNAL_ERROR);
    }

    @Test
    void everyErrorHasItsOwnName() {
        assertThat(ErrorCode.values()).extracting(ErrorCode::getCode).doesNotHaveDuplicates();
    }
}
