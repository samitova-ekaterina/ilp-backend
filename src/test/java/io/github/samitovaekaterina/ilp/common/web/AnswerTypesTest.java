package io.github.samitovaekaterina.ilp.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

class AnswerTypesTest {

    private final AnnotationConfigWebApplicationContext context = new AnnotationConfigWebApplicationContext();

    private ProbeController probe;

    private MockMvc mockMvc;

    @BeforeEach
    void startTheWeb() {
        context.setServletContext(new MockServletContext());
        context.register(Web.class, AnswerTypes.class, GlobalExceptionHandler.class, ProbeController.class);
        context.refresh();
        probe = context.getBean(ProbeController.class);
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @AfterEach
    void stopTheWeb() {
        context.close();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "text/plain",
                "application/json;q=0",
                "text/plain, application/json;q=0",
                "application/json;q=0, */*;q=1",
                "application/json;q=0, application/*",
                "application/*;q=0, */*",
                "application/*;q=0",
                "*/*;q=0",
                "application/json;charset=UTF-8;q=0, */*",
                "application/json;charset=ISO-8859-1;q=0"
            })
    void anAnswerThatIsNotTakenIsRefusedBeforeTheWork(String types) throws Exception {
        mockMvc.perform(post("/probe").header("Accept", types))
                .andExpect(status().isNotAcceptable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("common.bad-request"));

        assertThat(probe.works).hasValue(0);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "application/json",
                "application/json;q=0.1, text/plain",
                "application/json, application/*;q=0",
                "application/json;q=0, application/json",
                "application/*;q=0.1, */*;q=0",
                "*/*",
                "text/plain;q=0, */*",
                "application/json;charset=UTF-8",
                "application/json;charset=ISO-8859-1",
                "application/json;CHARSET=windows-1251",
                "application/json;charset=UTF-16LE",
                "application/json;charset=ISO-8859-1, application/json;charset=UTF-8",
                "application/json;charset=UTF-8, application/json;charset=ISO-8859-1",
                "application/json;charset=ISO-8859-1;q=0, */*",
                "*/*;charset=ISO-8859-1"
            })
    void anAnswerThatIsTakenComesInTheOneEncoding(String types) throws Exception {
        mockMvc.perform(post("/probe").header("Accept", types))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().bytes("{\"name\":\"Žodis\"}".getBytes(StandardCharsets.UTF_8)));

        assertThat(probe.works).hasValue(1);
    }

    @Test
    void typesThatCannotBeReadAreRefusedBeforeTheWork() throws Exception {
        mockMvc.perform(post("/probe").header("Accept", "application/json;charset=no such one"))
                .andExpect(status().isNotAcceptable());

        assertThat(probe.works).hasValue(0);
    }

    // What is named here is not sent back: the headers of an answer have a limit, and a long one would come after work.
    @Test
    void theParametersOfJsonStayOutOfTheAnswer() throws Exception {
        mockMvc.perform(post("/probe").header("Accept", "application/json;q=0.5;x=" + "a".repeat(8000)))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/json"));
    }

    @Test
    void aRequestWithoutTypesTakesEverything() throws Exception {
        mockMvc.perform(post("/probe")).andExpect(status().isOk());

        assertThat(probe.works).hasValue(1);
    }

    // A text keeps the encoding it is asked for in, and an address that does not name its type is not looked at.
    @Test
    void otherAnswersStayAsTheyWere() throws Exception {
        mockMvc.perform(get("/probe/text").header("Accept", "text/plain;charset=windows-1251"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("text/plain;charset=windows-1251"));
        mockMvc.perform(get("/probe/usual").header("Accept", "application/json;q=0"))
                .andExpect(status().isOk());
    }

    @Test
    void aKindOfJsonIsSentInTheOneEncodingToo() throws Exception {
        mockMvc.perform(get("/probe/kind").header("Accept", "application/probe+json;charset=ISO-8859-1"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/probe+json"));
    }

    @EnableWebMvc
    static class Web {}

    @RestController
    static class ProbeController {

        private final AtomicInteger works = new AtomicInteger();

        @PostMapping(path = "/probe", produces = MediaType.APPLICATION_JSON_VALUE)
        Map<String, String> change() {
            works.incrementAndGet();
            return Map.of("name", "Žodis");
        }

        @GetMapping("/probe/text")
        String text() {
            return "text";
        }

        @GetMapping(path = "/probe/kind", produces = "application/probe+json")
        Map<String, String> kind() {
            return Map.of("name", "kind");
        }

        @GetMapping("/probe/usual")
        Map<String, String> usual() {
            return Map.of("name", "usual");
        }
    }
}
