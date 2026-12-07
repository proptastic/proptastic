package io.proptastic.tiers;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * Holds the unit tier to its rule (AGENTS.md's "Test tiers"): no class among this suite's tests
 * starts a child process, opens a network connection or waits on the wall clock, by any path
 * through the code it calls. One that does is an integration test, and belongs in
 * src/integrationTest/java. Every module's unit suite has this test, from src/tiers.
 */
class UnitTierTest {
  private static final String OURS = "io.proptastic";

  @Test
  void noUnitTestReachesAProcessTheNetworkOrTheClock() throws URISyntaxException {
    var unit =
        Path.of(UnitTierTest.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    var classes = new ClassFileImporter().importPackages(OURS);
    var reached = reached(classes, unit);
    assertThat(reached)
        .as(
            "Unit test classes that reach a child process, the network or the wall clock, %d, "
                + "are integration tests: move each to src/integrationTest/java (AGENTS.md's "
                + "\"Test tiers\"), or take the call out of its path. Each's path to the call:%n%s",
            reached.size(), lines(reached))
        .isEmpty();
  }

  /** Each top-level class in the unit suite's output, by name, with its path to a banned call. */
  private static Map<String, String> reached(JavaClasses classes, Path unit) {
    var reach = new Reach(OURS + ".");
    var reached = new TreeMap<String, String>();
    for (var type : classes) {
      if (type.isTopLevelClass() && in(type, unit)) {
        reach
            .pathFrom(type, nested(classes, type))
            .ifPresent(path -> reached.put(type.getName(), path));
      }
    }
    return reached;
  }

  private static boolean in(JavaClass type, Path unit) {
    return type.getSource()
        .filter(source -> source.getUri().getScheme().equals("file"))
        .map(source -> Path.of(source.getUri()).startsWith(unit))
        .orElse(false);
  }

  /** Its nested, local and anonymous classes, whose code is its own. */
  private static List<JavaClass> nested(JavaClasses classes, JavaClass type) {
    return classes.stream()
        .filter(other -> other.getName().startsWith(type.getName() + "$"))
        .toList();
  }

  private static String lines(Map<String, String> reached) {
    var out = new StringBuilder();
    reached.forEach(
        (type, path) -> out.append("  ").append(type).append(": ").append(path).append('\n'));
    return out.toString();
  }
}
