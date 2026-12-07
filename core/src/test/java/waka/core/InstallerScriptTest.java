package waka.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** Guards the promises the Inno Setup script makes: per-user, no admin, user data kept. */
class InstallerScriptTest {

    private static final Path SCRIPT = Path.of("..", "installer", "waka.iss");

    @Test
    void installsPerUserWithoutAdminAndKeepsUserData() throws IOException {
        String iss = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        // Comments may name the user folders to explain why they are left alone.
        String lower = iss.lines()
                .filter(line -> !line.stripLeading().startsWith(";"))
                .reduce("", (a, b) -> a + b + "\n")
                .toLowerCase(Locale.ROOT);

        assertTrue(iss.contains("PrivilegesRequired=lowest"), "installer must not ask for admin");
        assertFalse(lower.contains("privilegesrequiredoverridesallowed"), "no elevation option");
        assertTrue(iss.contains("DefaultDirName={autopf}\\Waka"), "per-user Programs folder");
        assertTrue(iss.contains("Compression=lzma2"), "LZMA2 compression");
        assertTrue(iss.contains("WizardStyle=modern dynamic"), "wizard follows Windows dark mode");
        assertTrue(iss.contains("..\\dist\\target\\app-image\\Waka\\*"), "ships the jpackage image");
        assertTrue(iss.contains("..\\assets\\audio\\README.md"), "ships the empty audio folder");

        assertFalse(lower.contains("[uninstalldelete]"), "uninstall must not delete user data");
        assertFalse(lower.contains("{userappdata}"), "never touches %APPDATA%\\Waka");
        assertFalse(lower.contains("wekafiles"), "never touches the shared Weka home");
    }
}
