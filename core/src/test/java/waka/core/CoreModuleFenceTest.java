package waka.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreModuleFenceTest {

    @Test
    void coreMainSourcesNeverImportJavafx() throws IOException {
        Path coreMainJava = resolveCoreMainJava();
        List<String> violations = new ArrayList<>();

        try (Stream<Path> paths = Files.walk(coreMainJava)) {
            List<Path> javaFiles = paths
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".java"))
                    .toList();
            assertTrue(!javaFiles.isEmpty(), "Expected Java source files under " + coreMainJava);

            for (Path file : javaFiles) {
                List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                for (int i = 0; i < lines.size(); i++) {
                    String trimmed = lines.get(i).trim();
                    if (trimmed.startsWith("import javafx.") || trimmed.startsWith("import static javafx.")) {
                        violations.add(coreMainJava.relativize(file) + ":" + (i + 1) + " -> " + trimmed);
                    }
                }
            }
        }

        assertTrue(violations.isEmpty(), "Forbidden JavaFX imports in core: " + violations);
    }

    private static Path resolveCoreMainJava() {
        Path moduleRelative = Path.of("src", "main", "java");
        if (Files.isDirectory(moduleRelative)) {
            return moduleRelative;
        }
        Path reactorRelative = Path.of("core", "src", "main", "java");
        if (Files.isDirectory(reactorRelative)) {
            return reactorRelative;
        }
        throw new IllegalStateException("Cannot locate core/src/main/java from " + Path.of("").toAbsolutePath());
    }
}
