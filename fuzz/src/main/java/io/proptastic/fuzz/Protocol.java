package io.proptastic.fuzz;

import io.proptastic.Fuzzing;
import java.io.PrintStream;

/**
 * Protocol 1's answers, one line each, tab-separated, to the stream the CLI reads (decision 70).
 */
final class Protocol {
  static final String VERSION = "1";

  private final PrintStream out;

  Protocol(PrintStream out) {
    this.out = out;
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
  void searched(Fuzzing.Progress progress) {
    say(
        "SEARCHED",
        progress.tries(),
        progress.valid(),
        progress.kept(),
        progress.edgesReached(),
        progress.edgesLoaded());
  }
}
