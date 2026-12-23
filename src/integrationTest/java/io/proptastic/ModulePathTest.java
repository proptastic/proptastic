package io.proptastic;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opentest4j.AssertionFailedError;

/**
 * A test that's a module of its own, compiled and run on the module path with what our POM brings
 * and no more: a module that needed JSpecify's annotations would stop it compiling.
 */
class ModulePathTest {
  private static final String SHOP =
      """
      package shop;

      import static io.proptastic.Proptastic.*;

      import io.proptastic.StepBuilder;

      public class Shop {
        public record Line(int quantity) {}

        @StepBuilder
        interface Till {
          void add(int coins);
        }

        static void property() {
          PROPERTY.check(line -> {
            if (line.quantity() > 41) throw new AssertionError("too many");
          });
        }

        public static void main(String[] args) {
          System.out.println(TillSteps.class.getModule());
          try {
            property();
          } catch (AssertionError | IllegalArgumentException e) {
            System.out.println(e.getMessage());
          }
        }
      }
      """;

  @TempDir Path dir;

  @Test
  void aModulesPropertiesAndStepBuildersWork() throws Exception {
    var output = run("opens shop to io.proptastic;", "forAll(any(Line.class))");

    assertThat(output).startsWith("module shop\n").contains("pin it: .example(new Line(42))");
  }

  @Test
  void aPackageThatIsntOpenIsToldWhatToAdd() throws Exception {
    assertThat(run("", "forAll(any(Line.class))"))
        .contains("Add `opens shop to io.proptastic;` to its module-info.java");
  }

  @Test
  void aRecordOfAPackageThatIsntOpenIsStillShown() throws Exception {
    assertThat(run("", "forAll(integers().map(Line::new))"))
        .contains("shrunk counterexample: Line[quantity=42]");
  }

  private String run(String opens, String property) throws Exception {
    var info = "module shop { requires io.proptastic; " + opens + " }";
    var sources = Files.createDirectories(dir.resolve("src/shop"));
    Files.writeString(dir.resolve("src/module-info.java"), info);
    Files.writeString(sources.resolve("Shop.java"), SHOP.replace("PROPERTY", property));
    var out = dir.resolve("out").toString();
    var path = classes(Proptastic.class) + File.pathSeparator + classes(AssertionFailedError.class);
    var compile = List.of("javac", "-d", out, "-p", path, "--processor-module-path", path);
    assertThat(tool(with(compile, "src/module-info.java", "src/shop/Shop.java"))).isEmpty();
    var run = with(List.of("java"), "-Dproptastic.seed=0x1", "-Dproptastic.corpus=off");
    run.addAll(resources());
    return tool(with(run, "-p", path + File.pathSeparator + out, "-m", "shop/shop.Shop"));
  }

  private static List<String> with(List<String> command, String... more) {
    var line = new ArrayList<>(command);
    line.addAll(List.of(more));
    return line;
  }

  private static Path classes(Class<?> type) throws URISyntaxException {
    return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
  }

  /** Nothing for the library's jar. Run from its class folder, its resources are in another. */
  private static List<String> resources() throws URISyntaxException {
    if (!Files.isDirectory(classes(Proptastic.class))) {
      return List.of();
    }
    var table = Path.of(Proptastic.class.getResource("case-pairs.txt").toURI());
    return List.of("--patch-module", "io.proptastic=" + table.resolve("../../..").normalize());
  }

  private String tool(List<String> line) throws IOException, InterruptedException {
    var command = new ArrayList<>(line);
    var bin = Path.of(System.getProperty("java.home"), "bin", command.get(0));
    command.set(0, bin.toString());
    var process =
        new ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true).start();
    try (var reader = process.inputReader(StandardCharsets.UTF_8)) {
      var output = reader.lines().collect(Collectors.joining("\n"));
      process.waitFor();
      return output;
    }
  }
}
