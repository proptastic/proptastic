package io.proptastic.fuzz;

import io.proptastic.Fuzzing;
import java.io.PrintStream;
import java.util.List;

/**
 * Protocol 1's answers, one line each, tab-separated, to the stream the CLI reads (decision 70).
 */
final class Protocol {
  static final String VERSION = "1";

  /**
   * {@code READY}'s last field: this worker takes {@code FUZZ}'s sixth field, {@code <tries>}, and
   * a {@code <millis>} of 0 beside it as no time limit (decision 169).
   */
  static final String TRIES = "tries";

  private final PrintStream out;

  Protocol(PrintStream out) {
    this.out = out;
  }

  /** A line to say, its fields in order. */
  record Line(List<Object> fields) {
    static Line of(Object... fields) {
      return new Line(List.of(fields));
    }
  }

  void say(Line line) {
    say(line.fields().toArray());
  }

  synchronized void say(Object... fields) {
    var line = new StringBuilder();
    for (var field : fields) {
      line.append(line.length() == 0 ? "" : "\t").append(field);
    }
    out.println(line);
    out.flush();
  }

  /** {@code PROGRESS <tries> <valid> <kept> <features> <edges reached> <edges loaded>}. */
  void progress(Fuzzing.Progress progress) {
    say(
        "PROGRESS",
        progress.tries(),
        progress.valid(),
        progress.kept(),
        progress.features(),
        progress.edgesReached(),
        progress.edgesLoaded());
  }

  /** {@code SEARCHED <tries> <valid> <kept> <edges reached> <edges loaded>}. */
  static Line searched(Fuzzing.Progress progress) {
    return Line.of(
        "SEARCHED",
        progress.tries(),
        progress.valid(),
        progress.kept(),
        progress.edgesReached(),
        progress.edgesLoaded());
  }
}
