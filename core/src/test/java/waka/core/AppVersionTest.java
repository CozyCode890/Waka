package waka.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The version shown in About and compared by the update check must match the Maven version and
 * the installer's default, so a release never ships two different numbers.
 */
class AppVersionTest {

    @Test
    void appMetadataMatchesMavenAndInstallerVersions() throws IOException {
        String rootPom = Files.readString(Path.of("..", "pom.xml"), StandardCharsets.UTF_8);
        Matcher pom = Pattern.compile("<artifactId>waka</artifactId>\\s*<version>([^<]+)</version>")
                .matcher(rootPom);
        assertTrue(pom.find(), "root pom must declare the waka project version");
        assertEquals(pom.group(1), AppMetadata.APP_VERSION);

        String iss = Files.readString(Path.of("..", "installer", "waka.iss"), StandardCharsets.UTF_8);
        assertTrue(iss.contains("#define AppVersion \"" + AppMetadata.APP_VERSION + "\""),
                "installer default version must match AppMetadata.APP_VERSION");
    }
}
