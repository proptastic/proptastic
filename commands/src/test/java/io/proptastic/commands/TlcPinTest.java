package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * TLC and Lake for the build plugins: the pinned jar, a spec's graph, and Lean's build.
 *
 * <p>What runs neither TLC nor Lake; TlcTest, in the integration tier, runs them.
 */
class TlcPinTest {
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
  void theSpecsATestFollowsAreThoseWithAConfigOfTheirOwnName() throws IOException {
    assertThat(Tlc.specs(dir.resolve("none"))).isEmpty();
    assertThat(Tlc.specs(specs("3"))).containsExactly("Counter");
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

  private static Path lake(Path bin, String script) throws IOException {
    var lake = Files.writeString(bin.resolve("lake"), "#!/bin/sh\n" + script + "\n");
    Files.setPosixFilePermissions(lake, PosixFilePermissions.fromString("rwxr-xr-x"));
    return lake;
  }
}
