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

  /**
   * A property that already failed, on a pinned example, its saved counterexample or an entry of
   * its corpus, so it wasn't searched on: its id, its name, and what it said.
   */
  record Already(String id, String name, String said) {}

  /** An input of {@code property}'s, by the manifest's id, that hung, as written. */
  record Hang(String property, Path file) {}

  long tries;

  /** Tries no filter or assumption rejected; a worker's only. */
  Optional<Long> valid = Optional.empty();

  long kept;

  /** Branches reached, and loaded, in the covered packages; a worker's only. */
  Optional<Long> reached = Optional.empty();

  Optional<Long> loaded = Optional.empty();

  /** Each property's counterexample, and each property that already failed, in the order met. */
  final List<Found> found = new ArrayList<>();

  final List<Already> already = new ArrayList<>();

  final List<Hang> hangs = new ArrayList<>();

  /** The inputs running when a worker ended, as written. */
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
    copy.found.addAll(found);
    copy.already.addAll(already);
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

  /**
   * The status fuzz exits with: 1 when it found something new, whatever else it met; 130 when it
   * was stopped; 3 when all it met was a failure a property already had, or an input that hung;
   * else 0.
   */
  int exit() {
    if (!found.isEmpty()) {
      return 1;
    }
    if (stopped) {
      return 130;
    }
    return already.isEmpty() && hangs.isEmpty() ? 0 : 3;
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
