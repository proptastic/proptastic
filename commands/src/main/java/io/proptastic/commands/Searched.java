package io.proptastic.commands;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** What a {@code fuzz} search did, of every property it searched, as proptastic-rs keeps it. */
public final class Searched {
  /** The property a counterexample was found for, by the manifest's id, and the counterexample. */
  record Found(String property, Optional<String> counterexample) {}

  /** A failure before the search began: the property, and what it said. */
  record Before(String property, String said) {}

  long tries;

  /** Tries no filter or assumption rejected; a worker's only. */
  Optional<Long> valid = Optional.empty();

  long kept;

  /** Branches reached, and loaded, in the covered packages; a worker's only. */
  Optional<Long> reached = Optional.empty();

  Optional<Long> loaded = Optional.empty();

  Optional<Found> found = Optional.empty();
  Optional<Before> before = Optional.empty();

  /** The inputs that hung, and those running when a worker ended, as written. */
  final List<Path> hangs = new ArrayList<>();

  final List<Path> crashes = new ArrayList<>();

  /** What else the person should know: a test that isn't a property, one that didn't start. */
  final List<String> notes = new ArrayList<>();

  Duration elapsed = Duration.ZERO;

  /** The command it ran: the worker's, or the build's. */
  String ran = "";

  /** The build failed in a round, and no property did: its last lines. */
  Optional<List<String>> hostFailed = Optional.empty();

  /** Whether the person stopped it. */
  boolean stopped;

  /** A copy, so a search can go on while this is read. */
  Searched copy() {
    var copy = new Searched();
    copy.tries = tries;
    copy.valid = valid;
    copy.kept = kept;
    copy.reached = reached;
    copy.loaded = loaded;
    copy.found = found;
    copy.before = before;
    copy.hangs.addAll(hangs);
    copy.crashes.addAll(crashes);
    copy.notes.addAll(notes);
    copy.elapsed = elapsed;
    copy.ran = ran;
    copy.hostFailed = hostFailed;
    copy.stopped = stopped;
    return copy;
  }

  /**
   * Whether the person stopped the search, as the build tool says: a round they stopped is no build
   * that failed.
   */
  public void setStopped(boolean stopped) {
    this.stopped = stopped;
    if (stopped) {
      hostFailed = Optional.empty();
    }
  }

  /** How long it searched. */
  public void setElapsed(Duration elapsed) {
    this.elapsed = elapsed;
  }

  /** The command it ran, as the person would type it. */
  public void setRan(String ran) {
    this.ran = ran;
  }
}
