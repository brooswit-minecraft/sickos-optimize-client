package io.github.brooswitminecraft.sickosoptimizeclient;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ConfigMenuTranslationsTest {
    @Test
    void everyDeclaredOptimizerSettingHasAReadableMenuLabel() throws Exception {
        // This suite intentionally does not load Minecraft/NeoForge classes.
        String source = Files.readString(Path.of("src/main/java/io/github/brooswitminecraft/sickosoptimizeclient/SickosOptimizeClientMod.java"));
        var keys = Pattern.compile("\\.define(?:InRange)?\\(\"([^\"]+)\"").matcher(source);
        try (var stream = getClass().getResourceAsStream("/assets/sickosoptimizeclient/lang/en_us.json")) {
            assertNotNull(stream);
            String labels = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            int count = 0;
            while (keys.find()) {
                String key = "sickosoptimizeclient.configuration." + keys.group(1);
                assertTrue(Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\"[^\"]+\"").matcher(labels).find(), "Missing " + key);
                count++;
            }
            assertTrue(count >= 12, "No optimizer config schema found");
        }
    }
}
