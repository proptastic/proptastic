package io.proptastic.commands;

import io.proptastic.core.Events;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A property's last event, {@code events/<name>.json} in proptastic's directory, {@code
 * proptastic.events/v1}: a pass, a failure, or a reason this doesn't know. The line is kept as the
 * library wrote it, for the formats that pass it on.
 */
public sealed interface Event {
  /** The line as the library wrote it. */
  String line();

  /** The property's name as its header prints it, and when it started. */
  String property();

  Optional<Instant> started();

  /**
   * Whether it's the run's that began at {@code start}: started at or after it (decision 61),
   * never by a file's time.
   */
  default boolean startedSince(Instant start) {
    return started().map(started -> !started.isBefore(start)).orElse(false);
  }

  /** A pass's numbers, for {@code how sure}. */
  record HowSure(long passed, String unit) {}

  /** The model a pass followed. */
  record Model(String name, Optional<String> version, String kind, List<String> proved) {}

  /** One of a model's outcomes, with its count in the run. */
  record Outcome(
      String name,
      Optional<String> about,
      long count,
      Optional<String> unreachable,
      Optional<String> smallest) {}

  /** {@code property-passed}. */
  record Passed(Fields fields, String line) implements Event {
    @Override
    public String property() {
      return fields.text("property").orElse("");
    }

    @Override
    public Optional<Instant> started() {
      return instant(fields);
    }

    public long tries() {
      return fields.count("tries");
    }

    public long discarded() {
      return fields.count("discarded");
    }

    public long corpus() {
      return fields.count("corpus");
    }

    public String seed() {
      return fields.text("seed").orElse("");
    }

    public String profile() {
      return fields.text("profile").orElse("");
    }

    public long durationMs() {
      return fields.count("durationMs");
    }

    public Optional<HowSure> howSure() {
      return fields
          .object("howSure")
          .map(sure -> new HowSure(sure.count("passed"), sure.text("unit").orElse("")));
    }

    public Optional<Model> model() {
      return fields
          .object("model")
          .map(
              model ->
                  new Model(
                      model.text("name").orElse(""),
                      model.text("version"),
                      model.text("kind").orElse(""),
                      model.strings("proved")));
    }

    /** The model's outcomes, when it followed one. */
    public Optional<List<Outcome>> outcomes() {
      if (!(fields.raw("outcomes") instanceof List<?>)) {
        return Optional.empty();
      }
      return Optional.of(fields.objects("outcomes").stream().map(Passed::outcome).toList());
    }

    private static Outcome outcome(Fields outcome) {
      return new Outcome(
          outcome.text("name").orElse(""),
          outcome.text("about"),
          outcome.count("count"),
          outcome.text("unreachable"),
          outcome.text("smallest"));
    }

    /** What {@code classify} counted, by label, in the library's order. */
    public Map<String, Long> statistics() {
      var counted = new LinkedHashMap<String, Long>();
      fields
          .object("statistics")
          .ifPresent(
              statistics ->
                  statistics
                      .map()
                      .forEach(
                          (label, count) -> {
                            if (count instanceof Number number) {
                              counted.put(String.valueOf(label), number.longValue());
                            }
                          }));
      return counted;
    }
  }

  /** {@code property-failed}. */
  record Failed(Fields fields, String line) implements Event {
    @Override
    public String property() {
      return fields.text("property").orElse("");
    }

    @Override
    public Optional<Instant> started() {
      return instant(fields);
    }

    /** The counterexample's id, {@code c} and 8 hex digits, when it was saved. */
    public Optional<String> id() {
      return fields.text("id");
    }

    /** The pinned example that failed, numbered from 1, when one did. */
    public Optional<Long> example() {
      return fields.number("example");
    }

    public Optional<Long> tries() {
      return fields.number("tries");
    }

    public Optional<String> seed() {
      return fields.text("seed");
    }

    public boolean flaky() {
      return fields.flag("flaky");
    }

    /** The input as the failure printed it. */
    public String input() {
      return fields.object("counterexample").flatMap(input -> input.text("text")).orElse("");
    }

    public Optional<String> pin() {
      return fields.text("pin");
    }

    public Optional<String> rerun() {
      return fields.text("rerun");
    }

    public Optional<String> assertion() {
      return fields.text("assertion").filter(said -> !said.isEmpty());
    }

    public Optional<Manifest.At> location() {
      return fields
          .object("location")
          .map(at -> new Manifest.At(at.text("path").orElse(""), at.count("line")));
    }

    /** proptastic's report, as the library printed it. */
    public String rendered() {
      return fields.text("rendered").orElse("");
    }
  }

  /** An event with a reason this doesn't know, as within v1 events gain reasons. */
  record Other(Fields fields, String line) implements Event {
    @Override
    public String property() {
      return fields.text("property").orElse("");
    }

    @Override
    public Optional<Instant> started() {
      return instant(fields);
    }
  }

  private static Optional<Instant> instant(Fields fields) {
    try {
      return fields.text("started").map(Instant::parse);
    } catch (DateTimeParseException e) {
      return Optional.empty();
    }
  }

  /** The event of the property whose exact id is {@code id}, in proptastic's directory. */
  static Optional<Event> read(Path dir, String id) {
    var file = Events.file(dir, id);
    try {
      return Optional.of(parse(Files.readString(file, StandardCharsets.UTF_8)));
    } catch (NoSuchFileException e) {
      return Optional.empty();
    } catch (IOException | IllegalArgumentException e) {
      throw Failure.Code.DISK.with("couldn't read " + file + ": " + e.getMessage());
    }
  }

  /** An event's line; throws {@link IllegalArgumentException} for one that isn't v1's. */
  static Event parse(String text) {
    var line = text.strip();
    var fields = Fields.read(line);
    var schema = fields.text("schema").orElse("");
    if (!schema.equals(Events.SCHEMA)) {
      throw new IllegalArgumentException("it isn't a " + Events.SCHEMA + " event");
    }
    return switch (fields.text("reason").orElse("")) {
      case "property-passed" -> new Passed(fields, line);
      case "property-failed" -> new Failed(fields, line);
      default -> new Other(fields, line);
    };
  }
}
