package io.github.samitovaekaterina.ilp.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.samitovaekaterina.ilp.IntegrationTestBase;
import io.github.samitovaekaterina.ilp.storage.service.FileKind;
import io.github.samitovaekaterina.ilp.storage.service.FileStorage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.test.web.servlet.MockMvc;

class StorageLayerIT extends IntegrationTestBase {

    @Autowired
    private FileStorage storage;

    @Autowired
    private StorageSettings settings;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void theApplicationKeepsTheFilesOfATestInTheFolderOfTheTests() {
        byte[] content = "a lesson".getBytes(StandardCharsets.UTF_8);

        String key = storage.put(FileKind.MATERIAL, new ByteArrayResource(content));

        assertThat(folder().resolve(key)).hasBinaryContent(content);
        storage.delete(key);
    }

    @Test
    void aStorageThatCannotBeUsedShowsInTheGeneralHealthAndStopsNeitherADeploymentNorTheServer() throws Exception {
        Path away = folder().resolveSibling(folder().getFileName() + "-away");
        Files.move(folder(), away);
        try {
            mockMvc.perform(get("/actuator/health"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.status").value("DOWN"))
                    .andExpect(jsonPath("$.components").doesNotExist());
            // The pipeline waits for the readiness after a deployment, and Render watches the liveness.
            mockMvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
            mockMvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
        } finally {
            Files.move(away, folder());
        }
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    private Path folder() {
        return Path.of(settings.disk().folder());
    }
}
