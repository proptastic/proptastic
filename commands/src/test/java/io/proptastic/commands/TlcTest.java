package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** TLC and Lake for the build plugins: the pinned jar, a spec's graph, and Lean's build. */
class TlcTest {
  private static final String SPEC =
      """
      ---- MODULE Counter ----
      EXTENDS Naturals
      CONSTANT Max
      VARIABLE i
      Init == i = 0
      Increment == i < Max /\\ i' = i + 1
      Next == Increment
      ====
      """;

  @TempDir Path dir;

  private Path specs(String max) throws IOException {
    var tla = Files.createDirectories(dir.resolve("models/tla"));
    Files.writeString(tla.resolve("Counter.tla"), SPEC);
    Files.writeString(
        tla.resolve("Counter.cfg"), "CONSTANT Max = " + max + "\nINIT Init\nNEXT Next\n");
    Files.writeString(tla.resolve("Helper.tla"), "---- MODULE Helper ----\n====\n");
    return tla;
  }

  @Test
  void aJarThatIsntThePinnedTlcIsRefused() throws IOException {
    var jar = Files.writeString(dir.resolve("tla2tools-1.7.4.jar"), "not TLC");
    assertThatThrownBy(() -> Tlc.fetch(jar))
        .hasMessageContaining("tla2tools-1.7.4.jar's sha256 is ")
        .hasMessageEndingWith(
            ", not TLC 1.7.4's " + Tlc.SHA256 + ": delete it, and it's fetched again");
  }

  @Test
  void theSpecsATestFollowsAreThoseWithAConfigOfTheirOwnName() throws IOException {
    assertThat(Tlc.specs(dir.resolve("none"))).isEmpty();
    assertThat(Tlc.specs(specs("3"))).containsExactly("Counter");
  }

  @Test
  void tlcDumpsTheGraphAFollowingTestReadsAndItsComparedInAnyOrder() throws IOException {
    var tla = specs("2");
    var jar = Tlc.fetch(Path.of(System.getProperty("tlc.jar")));
    var javaCommand = Path.of(System.getProperty("java.home"), "bin", "java");
    var dot =
        new Tlc.Checker(javaCommand, jar).dump(tla, "Counter", dir.resolve("work")).orElseThrow();
    assertThat(Files.readString(dot)).contains("Increment").contains("i = 2");
    var committed = tla.resolve("Counter.dot");
    assertThat(Tlc.same(dot, committed)).isFalse();
    var lines = new ArrayList<>(Files.readAllLines(dot));
    Collections.reverse(lines);
    Files.write(committed, lines);
    assertThat(Tlc.same(dot, committed)).isTrue();
    Files.writeString(tla.resolve("Counter.cfg"), "INIT Init\nNEXT Next\n");
    assertThatThrownBy(
            () -> new Tlc.Checker(javaCommand, jar).dump(tla, "Counter", dir.resolve("broken")))
        .hasMessageContaining("TLC couldn't check Counter.tla (exit ")
        .hasMessageContaining("so its graph wasn't dumped:");
  }

  @Test
  void aSpecPastTenThousandStatesHasNoGraphAndSaysWhy() throws IOException {
    var jar = Tlc.fetch(Path.of(System.getProperty("tlc.jar")));
    var checker = new Tlc.Checker(Path.of(System.getProperty("java.home"), "bin", "java"), jar);
    assertThat(checker.dump(specs("9999"), "Counter", dir.resolve("most"))).isPresent();
    assertThat(checker.dump(specs("10000"), "Counter", dir.resolve("past"))).isEmpty();
    assertThat(Tlc.undumped("models/tla/Counter.tla"))
        .isEqualTo(
            "proptastic: models/tla/Counter.tla has more than 10,000 states, too many for a graph"
                + " worth committing, so none is written: a test follows it by TLC traces");
  }

  @Test
  void lakeIsFoundOnThePathThenWhereElanPutsIt() throws IOException {
    var bin = Files.createDirectories(dir.resolve("bin"));
    var elan = Files.createDirectories(dir.resolve("elan/bin"));
    assertThat(Lake.find(Map.of("PATH", bin.toString()), dir)).isEmpty();
    var elans = lake(elan, "exit 0");
    assertThat(Lake.find(Map.of("ELAN_HOME", dir.resolve("elan").toString()), dir)).contains(elans);
    var home = Files.createDirectories(dir.resolve(".elan/bin"));
    var homes = lake(home, "exit 0");
    assertThat(Lake.find(Map.of(), dir)).contains(homes);
    var onPath = lake(bin, "exit 0");
    assertThat(Lake.find(Map.of("PATH", bin.toString()), dir)).contains(onPath);
  }

  @Test
  void lakeBuildsOnceForTheSourcesAndAFailedBuildSaysWhatLakePrinted() throws IOException {
    var project = Files.createDirectories(dir.resolve("models/lean"));
    assertThat(Lake.project(project)).isFalse();
    Files.writeString(project.resolve("lakefile.toml"), "name = \"counter\"\n");
    Files.writeString(project.resolve("Counter.lean"), "def run (n : Nat) : Nat := n\n");
    assertThat(Lake.project(project)).isTrue();
    var bin = Files.createDirectories(dir.resolve("bin"));
    var lake = lake(bin, "mkdir -p .lake/build/bin && touch .lake/build/bin/counter\necho built");
    assertThat(Lake.build(lake, project)).isEqualTo(new Lake.Built(true, "built\n"));
    assertThat(Lake.build(lake, project).ran()).isFalse();
    Files.writeString(project.resolve("Counter.lean"), "def run (n : Nat) : Nat := n + 0\n");
    var failing = lake(Files.createDirectories(dir.resolve("failing")), "echo no proof\nexit 1");
    assertThatThrownBy(() -> Lake.build(failing, project))
        .hasMessageContaining("lake build failed in ")
        .hasMessageEndingWith("(exit 1):\nno proof");
    assertThat(Lake.missing(project))
        .contains("install elan (https://lean-lang.org/install)")
        .endsWith("A property that follows one fails until it's built.");
  }

  private static Path lake(Path bin, String script) throws IOException {
    var lake = Files.writeString(bin.resolve("lake"), "#!/bin/sh\n" + script + "\n");
    Files.setPosixFilePermissions(lake, PosixFilePermissions.fromString("rwxr-xr-x"));
    return lake;
  }
}
