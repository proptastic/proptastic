package docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;

/**
 * The Lean model template, which docs.proptastic.io serves at {@code /lean-model/}, is the counter
 * model the build checks: each Lean file and the toolchain are models/lean's own, which {@code lake
 * build} checks on every build, so the site never serves a template that doesn't build. Only its
 * lakefile is its own, naming the counter's library and program alone.
 */
class LeanTemplateTest {
  private static final List<String> SHARED =
      List.of("lean-toolchain", "Proptastic.lean", "Counter.lean", "CounterMain.lean");

  @Test
  void eachFileOfTheTemplateIsTheOneTheBuildChecks() throws IOException {
    var template = setting("docs.public").resolve("lean-model");
    var models = setting("docs.models").resolve("lean");
    for (var name : SHARED) {
      assertThat(Files.readString(template.resolve(name)))
          .as("docs/public/lean-model/%s isn't models/lean/%s: copy it over", name, name)
          .isEqualTo(Files.readString(models.resolve(name)));
    }
    try (var files = Files.list(template)) {
      assertThat(files.map(file -> file.getFileName().toString()))
          .containsExactlyInAnyOrder(
              "lakefile.toml",
              "lean-toolchain",
              "Proptastic.lean",
              "Counter.lean",
              "CounterMain.lean");
    }
  }

  @Test
  void theTemplatesLakefileBuildsTheCounterAndTheProtocol() throws IOException {
    var lakefile = Files.readString(setting("docs.public").resolve("lean-model/lakefile.toml"));
    assertThat(lakefile)
        .contains("name = \"Proptastic\"")
        .contains("name = \"Counter\"")
        .contains("name = \"counter\"\nroot = \"CounterMain\"");
    var built = Files.readString(setting("docs.models").resolve("lean/lakefile.toml"));
    assertThat(built).contains("name = \"counter\"\nroot = \"CounterMain\"");
  }

  private static Path setting(String key) {
    return Path.of(Objects.requireNonNull(System.getProperty(key), key + " isn't set"));
  }
}
