package io.github.samitovaekaterina.ilp.materials.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.log.CapturedLog;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.web.GlobalExceptionHandler;
import jakarta.servlet.FilterChain;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class UploadRefusalLogTest {

    private final UploadRefusalLog filter = new UploadRefusalLog();

    @Test
    void aRefusalIsWrittenWithItsReasonAndTheNumberOfTheUser() throws Exception {
        try (CapturedLog log = CapturedLog.of(UploadRefusalLog.class)) {
            pass("POST", "/api/v1/materials", ErrorCode.FILE_TOO_LARGE);

            assertThat(log.lines()).containsExactly("WARN material-upload refused: material.file-too-large, user 5");
            assertThat(log.fieldsOf(0))
                    .containsExactly(
                            "event.action=material-upload",
                            "event.outcome=failure",
                            "event.reason=material.file-too-large",
                            "user.id=5");
        }
    }

    @Test
    void anUploadThatWasTakenIsNotARefusal() throws Exception {
        assertThat(linesAfter("POST", "/api/v1/materials", null)).isEmpty();
    }

    @Test
    void aFailureOfTheServerIsNotARefusal() throws Exception {
        assertThat(linesAfter("POST", "/api/v1/materials", ErrorCode.INTERNAL_ERROR))
                .isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"GET, /api/v1/materials", "POST, /api/v1/groups", "POST, /api/v1/materials/K7M2P9XR4T"})
    void aRefusalOfAnotherActionIsNotARefusalOfAnUpload(String method, String address) throws Exception {
        assertThat(linesAfter(method, address, ErrorCode.BAD_REQUEST)).isEmpty();
    }

    private List<String> linesAfter(String method, String address, ErrorCode reason) throws Exception {
        try (CapturedLog log = CapturedLog.of(UploadRefusalLog.class)) {
            pass(method, address, reason);
            return log.lines();
        }
    }

    // The rest of the application is one step here: it answers and leaves the reason, if there is one.
    private void pass(String method, String address, ErrorCode reason) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, address);
        request.setAttribute(SignedInUser.REQUEST_ATTRIBUTE, 5L);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain rest = (passed, answer) -> {
            assertThat(passed).isSameAs(request);
            assertThat(answer).isSameAs(response);
            passed.setAttribute(GlobalExceptionHandler.REASON_ATTRIBUTE, reason);
        };

        filter.doFilter(request, response, rest);
    }
}
