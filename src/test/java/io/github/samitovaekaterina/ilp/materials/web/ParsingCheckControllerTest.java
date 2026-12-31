package io.github.samitovaekaterina.ilp.materials.web;

import static io.github.samitovaekaterina.ilp.materials.TestLibrary.CODE;
import static io.github.samitovaekaterina.ilp.materials.TestLibrary.OWNER;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.common.security.Role;
import io.github.samitovaekaterina.ilp.common.security.SignedInUser;
import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.materials.model.ProcessingStatus;
import io.github.samitovaekaterina.ilp.materials.model.ReasonCount;
import io.github.samitovaekaterina.ilp.materials.model.ShownRun;
import io.github.samitovaekaterina.ilp.materials.model.TaskNumbers;
import io.github.samitovaekaterina.ilp.materials.service.TestParsingCheck;
import io.github.samitovaekaterina.ilp.materials.web.ParsingReportResponse.Reason;
import io.github.samitovaekaterina.ilp.materials.web.ParsingReportResponse.Tasks;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;

class ParsingCheckControllerTest {

    private static final Authentication ANNA =
            new SignedInUser(OWNER, "anna@example.com", Set.of(Role.LEARNER)).toAuthentication();

    private final TestParsingCheck check = new TestParsingCheck();

    @Test
    void theReportIsAnsweredWithTheTasksThatAreNeitherFlaggedNorWithoutATypeAsRecognized() {
        check.material(ProcessingStatus.PARSED, 6, 3, 2, true);
        check.run = new ShownRun(TestParsingCheck.RUN, List.of(4, 9));
        check.tasks = new TaskNumbers(24, 1, 5);
        check.ready = 4;
        check.reasons.add(new ReasonCount("multiple_answers", 3));

        assertThat(new ParsingCheckController(check.reports()).ownReport(CODE, ANNA))
                .isEqualTo(new ParsingReportResponse(
                        CODE,
                        "Unit 5",
                        new Tasks(24, 18, 5, 1),
                        List.of(new Reason("multiple_answers", 3)),
                        List.of(4, 9),
                        3,
                        4,
                        6,
                        2,
                        true));
    }

    @Test
    void theReportNamesTheRefusalsOfAMissingMaterialAndOfOneThatIsNotParsed() throws NoSuchMethodException {
        Refuses named = ParsingCheckController.class
                .getMethod("ownReport", String.class, Authentication.class)
                .getAnnotation(Refuses.class);

        assertThat(named.value()).containsExactly(ErrorCode.MATERIAL_NOT_FOUND, ErrorCode.MATERIAL_NOT_PARSED);
    }
}
