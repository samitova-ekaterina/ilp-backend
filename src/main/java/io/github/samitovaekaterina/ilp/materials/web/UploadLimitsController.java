package io.github.samitovaekaterina.ilp.materials.web;

import io.github.samitovaekaterina.ilp.common.web.Refuses;
import io.github.samitovaekaterina.ilp.materials.service.UploadSettings;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The limits of an upload, so that the screen can name them before a file is sent. */
@RestController
@Tag(name = "Materials")
@RequestMapping("/api/v1/upload-limits")
public class UploadLimitsController {

    private final UploadSettings settings;

    public UploadLimitsController(UploadSettings settings) {
        this.settings = settings;
    }

    @GetMapping
    @ApiResponse(responseCode = "200", description = "The size of a file and the number of its pages.")
    @Refuses({})
    @Operation(
            summary = "Show the limits of an upload",
            description = "Returns how large the file of a material may be and how many pages it may have.")
    public UploadLimitsResponse uploadLimits() {
        return new UploadLimitsResponse(settings.maxFileSizeBytes(), settings.maxPages());
    }
}
