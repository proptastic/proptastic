package io.proptastic.commands;

import io.proptastic.core.Events;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A property's last event, {@code events/<name>.json} in proptastic's directory, {@code
 * proptastic.events/v1}: a pass, a failure, with a counterexample or none, or a reason this doesn't
 * know, as within v1 events gain reasons. Each of the library's events is stamped with its run and
 * when its property started, so an event is a command's run's when it started at or after the
 * command started the build, never by a file's time.
 */
public sealed interface Event {
  /** The directory the library writes events into, in proptastic's directory. */
  String DIR = "events";

  /** The line as the library wrote it, for the formats that pass it on. */
  String line();

  /** The library's stamp; none for an event of a reason this doesn't know. */
  Optional<Stamp> stamp();

  /** Whether this is the library's event of a property that started at or after {@code start}. */
  default boolean startedSince(long start) {
    return stamp().flatMap(Stamp::startedAt).map(started -> started >= start).orElse(false);
  }

  /**
   * What every one of the library's events carries.
   *
   * @param property the property as a failure's header names it, {@code SortTest#sortKeepsSize}
   * @param run the run's 16 hex digits, the same in every event one test process writes
   * @param started when the property started, as written: {@code 2026-12-02T21:24:13.120Z}
   */
  record Stamp(String edition, String property, String run, String started) {
    /** When the property started, in milliseconds; none when it isn't a moment in UTC. */
    public Optional<Long> startedAt() {
      return Moment.parse(started);
    }

    static Stamp of(Fields fields) {
      return new Stamp(
          fields.needed("edition"),
          fields.needed("property"),
          fields.needed("run"),
          fields.needed("started"));
    }
  }

  /** What the {@code how sure:} line is worked from. */
  record HowSure(long passed, String unit, double bound) {}

  /** The model or spec a pass followed. */
  record Model(String name, Optional<String> version, String kind, List<String> proved) {}

  /** One of a model's outcomes, or a spec's actions, with what the tries reached. */
  record Outcome(
      String name,
      Optional<String> about,
      long count,
      Optional<String> unreachable,
      Optional<String> smallest) {}

  /**
   * A {@code require} label a pass couldn't tell at the cap: its count, the percent asked, which
   * way it leans, the chance the lean is wrong and the chance a call needed.
   */
  record Incomplete(
      String label,
      long held,
      long tries,
      double needs,
      String leans,
      double chance,
      double certainty) {}

  /** {@code property-passed}. */
  record Passed(Stamp fixed, Fields fields, String line) implements Event {
    @Override
    public Optional<Stamp> stamp() {
      return Optional.of(fixed);
    }

    /** How many tries ran. */
    public long tries() {
      return fields.whole("tries");
    }

    /** How many tries a filter or an assumption rejected. */
    public long discarded() {
      return fields.whole("discarded");
    }

    /** How many corpus entries ran before the random tries. */
    public long corpus() {
      return fields.whole("corpus");
    }

    /**
     * The seed the random tries were drawn from, as a failure prints it: {@code 0x} and hex digits.
     */
    public String seed() {
      return fields.needed("seed");
    }

    /** The profile the run spent by: {@code local}, {@code pr} or {@code nightly}. */
    public String profile() {
      return fields.needed("profile");
    }

    /** The time the property was given, as it was set; none without one. */
    public Optional<String> budget() {
      return fields.text("budget");
    }

    /** How long the property took, in milliseconds. */
    public long durationMs() {
      return fields.whole("durationMs");
    }

    /** What {@code classify} counted, by label, in order of label. */
    public Map<String, Long> statistics() {
      return Reasons.sorted(fields.counts("statistics"));
    }

    /** Each {@code target} label's best score, {@code ""} for a score with no label. */
    public Optional<Map<String, Double>> targets() {
      return fields.object("targets").map(Reasons::scores);
    }

    /** What the {@code how sure:} line was worked from; none when no random try ran. */
    public Optional<HowSure> howSure() {
      return fields
          .object("howSure")
          .map(sure ->
              new HowSure(sure.whole("passed"), sure.needed("unit"), sure.decimal("bound")));
    }

    /** The model or spec the property followed; none when it followed none. */
    public Optional<Model> model() {
      return fields.object("model").map(Reasons::model);
    }

    /** The {@code require} labels it couldn't tell at the cap; none when it told them all. */
    public List<Incomplete> incomplete() {
      return fields
          .objectsIfThere("incomplete")
          .map(labels -> labels.stream().map(Reasons::incomplete).toList())
          .orElse(List.of());
    }

    /** Each of the model's outcomes and what the tries reached; none when it followed none. */
    public Optional<List<Outcome>> outcomes() {
      return fields
          .objectsIfThere("outcomes")
          .map(outcomes -> outcomes.stream().map(Reasons::outcome).toList());
    }
  }

  /** {@code property-failed}: on a pinned example, or on an input it found. */
  record Failed(Stamp fixed, Fields fields, String line) implements Event {
    @Override
    public Optional<Stamp> stamp() {
      return Optional.of(fixed);
    }

    /** The counterexample's id, {@code c} and 8 hex digits, when it found one. */
    public Optional<String> id() {
      return fields.text("id");
    }

    /** Which pinned example failed, counting from 1. */
    public Optional<Long> example() {
      return fields.number("example");
    }

    /** How many tries ran before the failure; none for a pinned example. */
    public Optional<Long> tries() {
      return fields.number("tries");
    }

    /** How many tries a filter or an assumption rejected; none for a pinned example. */
    public Optional<Long> discarded() {
      return fields.number("discarded");
    }

    /** How many steps shrinking took; none when it didn't shrink. */
    public Optional<Long> shrinkSteps() {
      return fields.number("shrinkSteps");
    }

    /** The seed the failing input was drawn from; none for a pinned example. */
    public Optional<String> seed() {
      return fields.text("seed");
    }

    /** Whether the input was shrunk. */
    public boolean shrunk() {
      return fields.flag("shrunk");
    }

    /** Whether the failing input was an entry of the property's corpus. */
    public boolean fromCorpus() {
      return fields.raw("fromCorpus") != null && fields.flag("fromCorpus");
    }

    /** Whether the input failed once and then passed when run again. */
    public boolean flaky() {
      return fields.flag("flaky");
    }

    /** The input as the failure printed it: {@code xs = [0, 0]}, or a stateful test's steps. */
    public String input() {
      return fields
          .object("counterexample")
          .orElseThrow(() -> new IllegalArgumentException("its counterexample isn't an object"))
          .needed("text");
    }

    /** The {@code pin it:} line, as source. */
    public Optional<String> pin() {
      return fields.text("pin");
    }

    /** The draws whose values didn't matter. */
    public List<String> failsForAny() {
      return fields.strings("failsForAny");
    }

    /** The {@code rerun:} line. */
    public Optional<String> rerun() {
      return fields.text("rerun");
    }

    /** The check's own message. */
    public Optional<String> assertion() {
      return fields.text("assertion");
    }

    /** Where the check failed, in the test's own source. */
    public Optional<Manifest.At> location() {
      return fields
          .object("location")
          .map(at -> new Manifest.At(at.needed("path"), at.whole("line")));
    }

    /** What {@code classify} counted, by label, in order of label; none when it counted nothing. */
    public Optional<Map<String, Long>> statistics() {
      return fields.raw("statistics") == null
          ? Optional.empty()
          : Optional.of(Reasons.sorted(fields.counts("statistics")));
    }

    /** How long the property took, in milliseconds. */
    public Optional<Long> durationMs() {
      return fields.number("durationMs");
    }

    /** proptastic's report, as the failure printed it after the check's message. */
    public String rendered() {
      return fields.needed("rendered");
    }
  }

  /** {@code property-inconclusive}: the property failed though no input broke its check. */
  record Inconclusive(Stamp fixed, Fields fields, String line) implements Event {
    @Override
    public Optional<Stamp> stamp() {
      return Optional.of(fixed);
    }

    /**
     * Why it failed: {@code healthCheck}, {@code gaveUp}, {@code coverage}, {@code outcomes},
     * {@code flaky} or {@code states}, or a cause added since.
     */
    public String why() {
      return fields.needed("why");
    }

    /** What it's about: the health checks, what discarded the most, the labels or the outcome. */
    public List<String> names() {
      return fields.strings("names");
    }

    /** How many tries ran and passed before it failed. */
    public long tries() {
      return fields.whole("tries");
    }

    /** How many tries a filter or an assumption rejected. */
    public long discarded() {
      return fields.whole("discarded");
    }

    /** The seed the random tries were drawn from. */
    public String seed() {
      return fields.needed("seed");
    }

    /** The {@code rerun:} line. */
    public Optional<String> rerun() {
      return fields.text("rerun");
    }

    /** The {@code rerun:} line, where the message doesn't have it already. */
    public Optional<String> rerunUnsaid() {
      return rerun().filter(line -> !rendered().contains(line));
    }

    /** How long the property took, in milliseconds. */
    public long durationMs() {
      return fields.whole("durationMs");
    }

    /** The failure's whole message. */
    public String rendered() {
      return fields.needed("rendered");
    }
  }

  /** An event of a reason this doesn't know, or the CLI's own {@code run-failed}. */
  record Other(String reason, String line) implements Event {
    @Override
    public Optional<Stamp> stamp() {
      return Optional.empty();
    }
  }

  /** The event's file of the property whose exact id is {@code id}, in proptastic's {@code dir}. */
  static Path file(Path dir, String id) {
    return Events.file(dir, id);
  }

  /** The last event of the property whose exact id is {@code id}; none when it has none. */
  static Optional<Event> read(Path dir, String id) {
    var file = file(dir, id);
    String text;
    try {
      text = Files.readString(file, StandardCharsets.UTF_8);
    } catch (NoSuchFileException e) {
      return Optional.empty();
    } catch (IOException e) {
      throw Failure.unreadable(file, String.valueOf(e.getMessage()));
    }
    try {
      return Optional.of(parse(text));
    } catch (IllegalArgumentException e) {
      throw Failure.unreadable(file, String.valueOf(e.getMessage()));
    }
  }

  /** Every property's last event in proptastic's {@code dir}, in order of their files' names. */
  static List<Event> readAll(Path dir) {
    var events = new ArrayList<Event>();
    for (var file : Listing.files(dir.resolve(DIR), ".json")) {
      try {
        events.add(parse(Files.readString(file, StandardCharsets.UTF_8)));
      } catch (IOException | IllegalArgumentException e) {
        throw Failure.unreadable(file, String.valueOf(e.getMessage()));
      }
    }
    return events;
  }

  /** One event's line; throws {@link IllegalArgumentException} saying what's wrong with it. */
  static Event parse(String text) {
    return Reasons.parse(text.strip());
  }
}
