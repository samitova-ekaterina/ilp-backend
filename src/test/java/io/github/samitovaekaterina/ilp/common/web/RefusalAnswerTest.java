package io.github.samitovaekaterina.ilp.common.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.error.RefusalException;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

class RefusalAnswerTest {

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new ProbeController())
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void aRefusalIsAnsweredWithTheStatusNameAndTextOfItsReason() throws Exception {
        mockMvc.perform(get("/probe/taken"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("user.email-taken"))
                .andExpect(jsonPath("$.detail").value(ErrorCode.EMAIL_TAKEN.getDetail()))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(header().doesNotExist("Retry-After"));
    }

    @Test
    void theDetailsOfARefusalStandBesideItsName() throws Exception {
        mockMvc.perform(get("/probe/counted"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("common.conflict"))
                .andExpect(jsonPath("$.pendingFlagCount").value(3));
        mockMvc.perform(get("/probe/taken"))
                .andExpect(jsonPath("$.pendingFlagCount").doesNotExist());
    }

    @Test
    void aRefusalThatPassesWithTimeTellsHowManySecondsToWait() throws Exception {
        mockMvc.perform(get("/probe/paused").param("milliseconds", "60000"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("auth.too-many-attempts"))
                .andExpect(header().string("Retry-After", "60"));
    }

    @Test
    void aPartOfASecondIsRoundedUpSoTheClientDoesNotComeBackTooEarly() throws Exception {
        mockMvc.perform(get("/probe/paused").param("milliseconds", "59200"))
                .andExpect(header().string("Retry-After", "60"));
        mockMvc.perform(get("/probe/paused").param("milliseconds", "300"))
                .andExpect(header().string("Retry-After", "1"));
    }

    @Test
    void theReasonStaysInTheRequestForTheLogAfterTheAnswer() throws Exception {
        mockMvc.perform(get("/probe/taken"))
                .andExpect(request().attribute(GlobalExceptionHandler.REASON_ATTRIBUTE, ErrorCode.EMAIL_TAKEN));
    }

    @RestController
    static class ProbeController {

        @GetMapping("/probe/taken")
        String taken() {
            throw new RefusalException(ErrorCode.EMAIL_TAKEN);
        }

        @GetMapping("/probe/counted")
        String counted() {
            throw new RefusalException(ErrorCode.CONFLICT, Map.of("pendingFlagCount", 3));
        }

        @GetMapping("/probe/paused")
        String paused(@RequestParam("milliseconds") long milliseconds) {
            throw new RefusalException(ErrorCode.TOO_MANY_ATTEMPTS, Duration.ofMillis(milliseconds));
        }
    }
}
