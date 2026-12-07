package io.proptastic.fuzz;

import io.proptastic.Fuzzing;
import io.proptastic.core.TypedChoices;
import java.time.Duration;
import java.util.List;
import java.util.Map;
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

  Search(Protocol protocol, Kept written) {
    this.protocol = protocol;
    this.written = written;
  }

  /**
   * What ends a search: {@code millis}, and {@code tries} when above 0, a {@code millis} of 0
   * beside them no time limit.
   */
  record Limits(long millis, long tries) {}

  /**
   * {@code FUZZ <property id> <test> <seed> <millis> [<tries>]}: says {@code STARTED} and the
   * search's progress, and returns its one last line, for the worker to say once it's ready for the
   * next.
   */
  Protocol.Line fuzz(String property, String test, long seed, Limits limits) {
    Fuzzing.arm(
        new Fuzzing.Plan(
            property,
            seed,
            Duration.ofMillis(limits.millis()),
            limits.tries(),
            protocol::progress,
            kept.computeIfAbsent(property, written::read)));
    protocol.say("STARTED", property, Long.getLong("proptastic.probes", 0));
    TestExecutionSummary summary;
    try {
      summary = run(test);
    } catch (org.junit.platform.commons.JUnitException unfound) {
      Fuzzing.disarm();
      return Protocol.Line.of("UNSTARTED", "no test " + test + ": " + unfound.getMessage());
    }
    var result = Fuzzing.result();
    if (result.isEmpty()) {
      Fuzzing.disarm();
      return notSearched(test, summary);
    }
    return ended(property, result.get());
  }

  /** A search's one last line, {@code FOUND} or {@code SEARCHED}, and what it kept, kept. */
  private Protocol.Line ended(String property, Fuzzing.Result result) {
    kept.put(property, result.kept());
    written.write(property, result);
    last.put(property, result.progress());
    if (result.found()) {
      // one more, so a find in the first second still shows what it reached (decision 70)
      protocol.progress(result.progress());
      var id = result.counterexample();
      return Protocol.Line.of("FOUND", id == null ? "-" : id, result.progress().tries());
    }
    return Protocol.searched(result.progress());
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
  private static Protocol.Line notSearched(String test, TestExecutionSummary summary) {
    if (summary.getTestsFoundCount() == 0) {
      return Protocol.Line.of("UNSTARTED", "no test " + test);
    }
    if (!summary.getFailures().isEmpty()) {
      var failure = summary.getFailures().get(0).getException();
      var first = String.valueOf(failure.getMessage()).lines().findFirst().orElse("");
      return Protocol.Line.of("ERROR", test + " failed before its search: " + first);
    }
    return Protocol.Line.of("NOT-A-PROPERTY", test);
  }
}
