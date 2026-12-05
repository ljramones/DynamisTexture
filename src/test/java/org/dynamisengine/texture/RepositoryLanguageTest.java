package org.dynamisengine.texture;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RepositoryLanguageTest {
  private static final String FIXTURES = "src/test/resources/fixtures/";
  private static final Set<String> ROOT_FILES =
      Set.of("pom.xml", "LICENSE", "NOTICE", ".gitignore", ".gitattributes");

  // Fixture manifest rows begin with a backtick-quoted path relative to the fixture root.
  private static void check(Path root, List<String> paths) throws Exception {
    Set<String> fixtures = new HashSet<>();
    Path manifest = root.resolve(FIXTURES + "README.md");
    if (Files.exists(manifest)) {
      for (String line : Files.readAllLines(manifest)) {
        if (line.startsWith("| `")) {
          fixtures.add(FIXTURES + line.substring(3, line.indexOf('`', 3)));
        }
      }
    }
    for (String file : paths) {
      if (file.startsWith("target/") || file.startsWith(".git/")) { continue; }
      boolean allowed;
      if (file.startsWith(FIXTURES) && !file.equals(FIXTURES + "README.md")) {
        allowed = fixtures.contains(file);
      } else {
        allowed = ROOT_FILES.contains(file) || file.endsWith(".java") || file.endsWith(".md")
            || file.matches("\\.github/workflows/[^/]+\\.yml")
            || file.matches("tools/.+\\.tsv") || file.matches("docs/benchmarks/[^/]+\\.csv");
      }
      assertTrue(allowed, () -> "Unapproved repository file: " + file);
    }
  }

  @Test void trackedFilesUseApprovedFormats() throws Exception {
    Process git = new ProcessBuilder("git", "ls-files", "-z").start();
    String names = new String(git.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    assertEquals(0, git.waitFor());
    check(Path.of("."), Arrays.asList(names.split("\0")));
  }

  @Test void rejectsPlantedScriptAndUnlistedFixture(@TempDir Path dir) throws Exception {
    for (String name : List.of("tools/example.py", FIXTURES + "unknown.png")) {
      Path planted = dir.resolve(name);
      Files.createDirectories(planted.getParent());
      Files.createFile(planted);
      assertThrows(AssertionError.class, () -> check(dir, List.of(name)));
    }
  }
}
