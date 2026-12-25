package net.frank.explorertent;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Beide Changelogs führen jede Version genau einmal, in gleicher Reihenfolge, die neueste passend zum Build. */
class ChangelogTest {

    private static final Pattern VERSION_HEADING = Pattern.compile("(?m)^## \\[(\\d+\\.\\d+\\.\\d+)]");

    @Test
    void everyVersionHeadingAppearsOnce() throws IOException {
        for (String file : List.of("CHANGELOG.md", "CHANGELOG_EN.md")) {
            List<String> versions = versions(file);
            assertEquals(versions.stream().distinct().toList(), versions, "Doppelte Überschrift in " + file);
        }
    }

    @Test
    void bothLanguagesListTheSameVersions() throws IOException {
        assertEquals(versions("CHANGELOG.md"), versions("CHANGELOG_EN.md"));
    }

    @Test
    void newestEntryMatchesModVersion() throws IOException {
        String version = Files.readAllLines(Path.of("gradle.properties")).stream()
                .filter(line -> line.startsWith("version="))
                .map(line -> line.substring("version=".length()).strip())
                .findFirst()
                .orElseThrow();
        assertEquals(version, versions("CHANGELOG.md").getFirst());
    }

    private static List<String> versions(String file) throws IOException {
        return VERSION_HEADING
                .matcher(Files.readString(Path.of(file)))
                .results()
                .map(match -> match.group(1))
                .toList();
    }
}
