package io.github.samitovaekaterina.ilp.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.EOFException;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.NoSuchFileException;
import java.util.stream.Stream;
import org.apache.catalina.connector.ClientAbortException;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.apache.tomcat.util.http.fileupload.FileUploadException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.web.csrf.MissingCsrfTokenException;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerTest {

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new ProbeController())
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void invalidInputReturns400InTheCommonFormat() throws Exception {
        mockMvc.perform(get("/probe/items/not-a-number"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("common.bad-request"));
    }

    @Test
    void unexpectedFailureReturns500WithoutInternalDetails() throws Exception {
        mockMvc.perform(get("/probe/failure"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("common.internal-error"))
                .andExpect(jsonPath("$.detail").value(ErrorCode.INTERNAL_ERROR.getDetail()))
                .andExpect(content().string(not(containsString("secret reason"))));
    }

    @Test
    void unexpectedFailureIsWrittenToTheLog(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/probe/failure")).andExpect(status().isInternalServerError());

        assertThat(output).contains("Server error");
    }

    @Test
    void mistakeOfTheClientIsNotWrittenToTheLogAsAServerError(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/probe/items/not-a-number")).andExpect(status().isBadRequest());

        assertThat(output).doesNotContain("Server error");
    }

    @Test
    void aFormWithAFileTheDiskDidNotTakeReturns500AndTheLogNamesNoFile(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/probe/upload-to-a-full-disk"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("common.internal-error"));

        assertThat(output)
                .contains("Server error")
                .contains("A form with a file could not be kept on the disk: java.nio.file.FileSystemException")
                .doesNotContain("secret");
    }

    @ParameterizedTest
    @MethodSource
    void aFailureOfTheDiskIsToldFromAFaultOfTheRequest(Throwable cause, HttpStatus status) {
        ResponseEntity<Object> answer = new GlobalExceptionHandler()
                .handleUnreadableForm(
                        new MultipartException("Failed to parse", cause),
                        new ServletWebRequest(new MockHttpServletRequest()));

        assertThat(answer.getStatusCode()).isEqualTo(status);
    }

    private static Stream<Arguments> aFailureOfTheDiskIsToldFromAFaultOfTheRequest() {
        return Stream.of(
                // The server wraps what the system has answered, and a full disk is told by a general kind.
                Arguments.of(
                        new FileUploadException("failed", new IOException("full")), HttpStatus.INTERNAL_SERVER_ERROR),
                Arguments.of(new FileNotFoundException("no folder"), HttpStatus.INTERNAL_SERVER_ERROR),
                Arguments.of(new NoSuchFileException("no folder"), HttpStatus.INTERNAL_SERVER_ERROR),
                Arguments.of(new ClientAbortException(new IOException("reset")), HttpStatus.BAD_REQUEST),
                Arguments.of(new FileUploadException("no boundary"), HttpStatus.BAD_REQUEST),
                Arguments.of(new EOFException(), HttpStatus.BAD_REQUEST),
                Arguments.of(null, HttpStatus.BAD_REQUEST));
    }

    @Test
    void aFormWithAFileThatCannotBeReadReturns400AndTheLogNamesOnlyTheKindOfTheCause(CapturedOutput output)
            throws Exception {
        mockMvc.perform(get("/probe/broken-upload"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("common.bad-request"))
                .andExpect(content().string(not(containsString("secret reason"))));

        assertThat(output)
                .contains("A form with a file could not be read: java.io.EOFException")
                .doesNotContain("secret reason")
                .doesNotContain("Server error");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/probe/broken-query", "/probe/refused-name"})
    void parametersTheServerOrItsFirewallRefusesReturn400AndTheTextIsNotWrittenToTheLog(
            String address, CapturedOutput output) throws Exception {
        mockMvc.perform(get(address))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("common.bad-request"))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(content().string(not(containsString("secret value"))));

        assertThat(output).doesNotContain("secret value").doesNotContain("Server error");
    }

    @Test
    void aFileOverTheLimitOfTheServerReturns413WithTheNameOfThatRefusal() throws Exception {
        mockMvc.perform(get("/probe/too-large"))
                .andExpect(status().isContentTooLarge())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("material.file-too-large"));
    }

    @Test
    void invalidFormReturns400WithTheFieldsToCorrect() throws Exception {
        mockMvc.perform(post("/probe/forms")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"email\":\"not-an-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("common.bad-request"))
                .andExpect(jsonPath("$.errors[?(@.field == 'name')].code").value("not-blank"))
                .andExpect(jsonPath("$.errors[?(@.field == 'email')].code").value("email"))
                .andExpect(content().string(not(containsString("not-an-email"))));
    }

    @Test
    void pageBelowTheMinimumReturns400NamingTheParameter() throws Exception {
        mockMvc.perform(get("/probe/pages").param("page", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("page"))
                .andExpect(jsonPath("$.errors[0].code").value("min"));
    }

    @Test
    void pageOfTheWrongTypeReturns400NamingTheParameter() throws Exception {
        mockMvc.perform(get("/probe/pages").param("page", "oops"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("page"))
                .andExpect(jsonPath("$.errors[0].code").value("type-mismatch"))
                .andExpect(content().string(not(containsString("oops"))));
    }

    @Test
    void missingPageReturns400NamingTheParameter() throws Exception {
        mockMvc.perform(get("/probe/pages"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("page"))
                .andExpect(jsonPath("$.errors[0].code").value("missing"));
    }

    @Test
    void pathVariableBelowTheMinimumReturns400NamingTheVariable() throws Exception {
        mockMvc.perform(get("/probe/items/0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("id"))
                .andExpect(jsonPath("$.errors[0].code").value("min"));
    }

    @Test
    void parameterWithoutAnExplicitNameIsNamedAsInTheAddress() throws Exception {
        mockMvc.perform(get("/probe/sizes").param("size", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("size"))
                .andExpect(jsonPath("$.errors[0].code").value("min"));
    }

    @Test
    void invalidFormNextToACheckedParameterReturns400WithTheFieldToCorrect() throws Exception {
        mockMvc.perform(post("/probe/forms-on-a-page")
                        .param("page", "0")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"email\":\"reader@example.com\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].code").value("not-blank"));
    }

    @Test
    void aFieldOfAFormThatIsNotFilledInGetsOnlyThisReasonThoughItIsAlsoTooShort() throws Exception {
        mockMvc.perform(post("/probe/forms")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\" \",\"email\":\"reader@example.com\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].code").value("not-blank"));
    }

    @Test
    void aFilledInFieldOfAFormThatIsTooShortIsNamedAsTooShort() throws Exception {
        mockMvc.perform(post("/probe/forms")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"a\",\"email\":\"reader@example.com\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].code").value("size"));
    }

    @Test
    void aParameterThatIsNotFilledInGetsOnlyThisReasonThoughItIsAlsoTooShort() throws Exception {
        mockMvc.perform(get("/probe/words").param("word", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("word"))
                .andExpect(jsonPath("$.errors[0].code").value("not-blank"));
    }

    @Test
    void invalidResultOfTheServerReturns500WithoutFieldsToCorrect() throws Exception {
        mockMvc.perform(get("/probe/broken-result"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("common.internal-error"))
                .andExpect(jsonPath("$.errors").doesNotExist());
    }

    @Test
    void aVisitorWhoIsNotSignedInGets401WithItsOwnName() throws Exception {
        mockMvc.perform(get("/probe/not-signed-in"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"))
                .andExpect(jsonPath("$.detail").value(ErrorCode.UNAUTHENTICATED.getDetail()))
                .andExpect(content().string(not(containsString("secret reason"))));
    }

    @Test
    void anActionThatIsNotAllowedGets403WithItsOwnName() throws Exception {
        mockMvc.perform(get("/probe/not-allowed"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("auth.forbidden"))
                .andExpect(jsonPath("$.detail").value(ErrorCode.FORBIDDEN.getDetail()))
                .andExpect(content().string(not(containsString("secret reason"))));
    }

    @Test
    void aRequestWithoutTheAntiForgeryTokenGets403WithANameOfItsOwn() throws Exception {
        mockMvc.perform(get("/probe/no-token"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("auth.csrf"))
                .andExpect(jsonPath("$.detail").value(ErrorCode.CSRF.getDetail()));
    }

    @Test
    void aRefusalIsNotWrittenToTheLogAsAServerError(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/probe/not-signed-in")).andExpect(status().isUnauthorized());

        assertThat(output).doesNotContain("Server error");
    }

    // Exists only in this test: the application has no request yet that can fail on demand.
    @RestController
    static class ProbeController {

        @GetMapping("/probe/items/{id}")
        String item(@PathVariable("id") @Min(1) long itemId) {
            return "item " + itemId;
        }

        @GetMapping("/probe/failure")
        String failure() {
            throw new IllegalStateException("secret reason");
        }

        @GetMapping("/probe/upload-to-a-full-disk")
        String uploadToAFullDisk() {
            throw new MultipartException("Failed to parse", new FileSystemException("/secret/name.pdf"));
        }

        @GetMapping("/probe/broken-upload")
        String brokenUpload() {
            throw new MultipartException("Failed to parse", new EOFException("secret reason"));
        }

        @GetMapping("/probe/broken-query")
        String brokenQuery() {
            throw new InvalidParameterException("Parameter [sort] with value [secret value] has been ignored");
        }

        @GetMapping("/probe/refused-name")
        String refusedName() {
            throw new RequestRejectedException("The parameter name \"secret value\" is not allowed.");
        }

        @GetMapping("/probe/too-large")
        String tooLarge() {
            throw new MaxUploadSizeExceededException(1);
        }

        @PostMapping("/probe/forms")
        String form(@Valid @RequestBody ProbeForm form) {
            return "accepted";
        }

        @GetMapping("/probe/pages")
        String page(@RequestParam("page") @Min(0) int pageIndex) {
            return "page " + pageIndex;
        }

        @GetMapping("/probe/sizes")
        String size(@RequestParam @Min(1) int size) {
            return "size " + size;
        }

        @GetMapping("/probe/words")
        String word(@RequestParam("word") @NotBlank @Size(min = 2) String word) {
            return "word " + word;
        }

        @PostMapping("/probe/forms-on-a-page")
        String formOnAPage(@RequestParam("page") @Min(0) int pageIndex, @Valid @RequestBody ProbeForm form) {
            return "accepted";
        }

        @GetMapping("/probe/not-signed-in")
        String notSignedIn() {
            throw new InsufficientAuthenticationException("secret reason");
        }

        @GetMapping("/probe/not-allowed")
        String notAllowed() {
            throw new AccessDeniedException("secret reason");
        }

        @GetMapping("/probe/no-token")
        String noToken() {
            throw new MissingCsrfTokenException(null);
        }

        @GetMapping("/probe/broken-result")
        @Min(0)
        int brokenResult() {
            return -1;
        }
    }

    record ProbeForm(
            @NotBlank @Size(min = 2) String name, @Email String email) {}
}
