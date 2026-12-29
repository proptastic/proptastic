package bench;

import io.proptastic.core.Plain;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * How long the library takes to run a property: the scenarios every edition of proptastic times
 * under the same names, each run in a JVM of its own. {@code just bench} runs it.
 *
 * <p>{@code first} is a JVM's first check, as a test run alone pays it, class loading included;
 * {@code after} is the median of the checks after it, as the JVM warms up. Both are at each
 * property's own number of tries, or at {@code PROPTASTIC_TRIES}.
 */
final class Bench {
  /** How long a scenario is timed for, once its first check has run. */
  private static final long TIMED_NANOS = 1_000_000_000L;

  /** The fewest checks timed after the first, however long one takes. */
  private static final int FEWEST = 5;

  private Bench() {}

  public static void main(String[] asked) throws IOException, InterruptedException {
    var words = List.of(asked);
    if (words.size() == 2 && words.get(0).equals("--one")) {
      time(named(words.get(1)));
      return;
    }
    var slow = words.contains("--slow");
    var names = words.stream().filter(word -> !word.equals("--slow")).toList();
    System.out.print(Plain.format("%-16s %12s %12s%n", "scenario", "first ms", "after ms"));
    for (var scenario : Scenarios.ALL) {
      var picked = names.isEmpty() || names.stream().anyMatch(scenario.name()::contains);
      if (picked && (slow || !scenario.slow())) {
        alone(scenario);
      }
    }
  }

  private static Scenario named(String name) {
    return Scenarios.ALL.stream()
        .filter(scenario -> scenario.name().equals(name))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("no scenario is called " + name));
  }

  /** Times {@code scenario} in a JVM of its own, whose files go to a directory of its own. */
  private static void alone(Scenario scenario) throws IOException, InterruptedException {
    var files = Files.createTempDirectory("proptastic-bench");
    var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    var classes = System.getProperty("java.class.path");
    var builder =
        new ProcessBuilder(java, "-cp", classes, Bench.class.getName(), "--one", scenario.name())
            .inheritIO();
    builder.environment().put("PROPTASTIC_DIR", files.toString());
    builder.environment().put("PROPTASTIC_CORPUS", files.resolve("corpus").toString());
    var ended = builder.start().waitFor();
    delete(files);
    if (ended != 0) {
      throw new IllegalStateException(scenario.name() + " couldn't be timed");
    }
  }

  /** Prints {@code scenario}'s line, timed here; what the properties print is dropped. */
  private static void time(Scenario scenario) {
    var out = System.out;
    System.setOut(new PrintStream(OutputStream.nullOutputStream(), false, StandardCharsets.UTF_8));
    var first = once(scenario);
    var started = System.nanoTime();
    var after = new ArrayList<Long>();
    while (!scenario.slow()
        && (after.size() < FEWEST || System.nanoTime() - started < TIMED_NANOS)) {
      after.add(once(scenario));
    }
    Collections.sort(after);
    var median = after.isEmpty() ? first : after.get(after.size() / 2);
    out.print(Plain.format("%-16s %12.3f %12.3f%n", scenario.name(), first / 1e6, median / 1e6));
  }

  /**
   * How many nanoseconds one check of {@code scenario} takes, which must end as the scenario says:
   * a benchmark of a property that stopped failing, or started to, times something else. What it
   * saved is deleted after, so the next check finds the failure again rather than replaying it.
   */
  private static long once(Scenario scenario) {
    var started = System.nanoTime();
    var failed = failed(scenario.check());
    var took = System.nanoTime() - started;
    if (failed != scenario.fails()) {
      throw new IllegalStateException(scenario.name() + " didn't end as it should");
    }
    delete(Path.of(System.getenv("PROPTASTIC_DIR"), "counterexamples"));
    return took;
  }

  private static boolean failed(Runnable check) {
    try {
      check.run();
      return false;
    } catch (AssertionError failure) {
      return true;
    }
  }

  private static void delete(Path files) {
    if (!Files.exists(files)) {
      return;
    }
    try (var paths = Files.walk(files)) {
      for (var path : paths.sorted(Comparator.reverseOrder()).toList()) {
        Files.delete(path);
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
