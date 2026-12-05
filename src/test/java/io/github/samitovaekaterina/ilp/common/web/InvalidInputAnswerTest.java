package io.github.samitovaekaterina.ilp.common.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.samitovaekaterina.ilp.common.error.InvalidInputException;
import io.github.samitovaekaterina.ilp.common.error.InvalidInputException.Violation;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

class InvalidInputAnswerTest {

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new ProbeController())
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void aBrokenRuleOfTheApplicationIsAnsweredLikeAFieldThatFailedValidation() throws Exception {
        mockMvc.perform(get("/probe/rules"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("common.bad-request"))
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[0].field").value("password"))
                .andExpect(jsonPath("$.errors[0].code").value("compromised"))
                .andExpect(jsonPath("$.errors[1].field").value("role"))
                .andExpect(jsonPath("$.errors[1].code").value("teacher-under-18"));
    }

    @RestController
    static class ProbeController {

        @GetMapping("/probe/rules")
        String rules() {
            throw new InvalidInputException(
                    List.of(new Violation("password", "compromised"), new Violation("role", "teacher-under-18")));
        }
    }
}
