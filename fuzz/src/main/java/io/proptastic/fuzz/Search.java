package io.proptastic.fuzz;

import io.proptastic.Fuzzing;
import io.proptastic.core.TypedChoices;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.junit.platform.launcher.listeners.TestExecutionSummary;

/**
 * One {@code FUZZ}: arms a search for the property, runs its test through JUnit's Launcher, and
 * says how it ended, in exactly one line. What a property kept is kept here too, and written to the
 * fuzz-only area ({@link Kept}), so its next search starts from it.
 */
final class Search {
  private final Protocol protocol;
  private final Kept written;
  private final Map<String, List<TypedChoices>> kept = new ConcurrentHashMap<>();
  private final Map<String, Fuzzing.Progress> last = new ConcurrentHashMap<>();

  Search(Protocol protocol, Path dir) {
    this.protocol = protocol;
    this.written = new Kept(dir);
  }

  /** {@code FUZZ <property id> <test> <seed> <millis>}. */
  void fuzz(String property, String test, long seed, long millis) {
    Fuzzing.arm(
        new Fuzzing.Plan(
            property,
            seed,
            Duration.ofMillis(millis),
            protocol::progress,
            kept.computeIfAbsent(property, written::read)));
    protocol.say("STARTED", property, Long.getLong("proptastic.probes", 0));
    var summary = ran(test);
    var result = Fuzzing.result();
    if (summary.isEmpty() || result.isEmpty()) {
      Fuzzing.disarm();
      summary.ifPresent(found -> notSearched(test, found));
      return;
    }
    ended(property, result.get());
  }

  /** The test run, or none when JUnit can't find it, which it says. */
  private Optional<TestExecutionSummary> ran(String test) {
    try {
      return Optional.of(run(test));
    } catch (org.junit.platform.commons.JUnitException unfound) {
      protocol.say("UNSTARTED", "no test " + test + ": " + unfound.getMessage());
      return Optional.empty();
    }
  }

  /** A search's one last line, {@code FOUND} or {@code SEARCHED}, and what it kept, kept. */
  private void ended(String property, Fuzzing.Result result) {
    kept.put(property, result.kept());
    written.write(property, result.kept());
    last.put(property, result.progress());
    if (result.found()) {
      var id = result.counterexample();
      protocol.say("FOUND", id == null ? "-" : id, result.progress().tries());
    } else {
      protocol.searched(result.progress());
    }
  }

  /** {@code CORPUS <property id>}: what this worker has kept for it. */
  void corpus(String property) {
    var progress = last.get(property);
    protocol.say(
        "ENTRIES",
        kept.getOrDefault(property, List.of()).size(),
        progress == null ? 0 : progress.features());
  }

  private static TestExecutionSummary run(String test) {
    var request =
        LauncherDiscoveryRequestBuilder.request()
            .selectors(DiscoverySelectors.selectMethod(test))
            .build();
    var listener = new SummaryGeneratingListener();
    LauncherFactory.create().execute(request, listener);
    return listener.getSummary();
  }

  /** The test ran no search: it wasn't found, it failed first, or it isn't a property. */
  private void notSearched(String test, TestExecutionSummary summary) {
    if (summary.getTestsFoundCount() == 0) {
      protocol.say("UNSTARTED", "no test " + test);
    } else if (!summary.getFailures().isEmpty()) {
      var failure = summary.getFailures().get(0).getException();
      var first = String.valueOf(failure.getMessage()).lines().findFirst().orElse("");
      protocol.say("ERROR", test + " failed before its search: " + first);
    } else {
      protocol.say("NOT-A-PROPERTY", test);
    }
  }
}
