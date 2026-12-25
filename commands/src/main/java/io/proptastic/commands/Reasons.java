package io.proptastic.commands;

import io.proptastic.core.Events;
import java.util.Comparator;
import java.util.Map;
import java.util.TreeMap;

/**
 * An event's line read by its reason, each of the library's checked whole when it's read, so a
 * field it needs and lacks is said then, as the CLI says it, never when a command reaches for it.
 */
final class Reasons {
  private Reasons() {}

  /** Labels in order of their code points, as UTF-8's bytes sort and the CLI sorts them. */
  static final Comparator<String> BY_CODE_POINT =
      (one, other) -> {
        var mine = one.codePoints().iterator();
        var theirs = other.codePoints().iterator();
        while (mine.hasNext() && theirs.hasNext()) {
          int compared = Integer.compare(mine.nextInt(), theirs.nextInt());
          if (compared != 0) {
            return compared;
          }
        }
        return Boolean.compare(mine.hasNext(), theirs.hasNext());
      };

  static Event parse(String line) {
    var fields = v1(line);
    var reason =
        fields
            .text("reason")
            .orElseThrow(() ->
                new IllegalArgumentException(
                    "isn't an event proptastic can read: it has no reason"));
    try {
      return switch (reason) {
        case "property-passed" -> passed(fields, line);
        case "property-failed" -> failed(fields, line);
        case "property-inconclusive" -> inconclusive(fields, line);
        default -> new Event.Other(reason, line);
      };
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException(
          "isn't a " + reason + " event proptastic can read: " + e.getMessage(), e);
    }
  }

  /** The object {@code line} holds, when it's a v1 event's. */
  private static Fields v1(String line) {
    Fields fields;
    try {
      fields = Fields.read(line);
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException(
          "isn't an event proptastic can read: " + e.getMessage(), e);
    }
    var schema = fields.text("schema").orElse("");
    if (!schema.equals(Events.SCHEMA)) {
      throw new IllegalArgumentException(
          schema.isEmpty()
              ? "isn't an event proptastic can read: it has no schema, " + Events.SCHEMA
              : "is a " + schema + " event, and this proptastic reads " + Events.SCHEMA);
    }
    return fields;
  }

  private static Event.Passed passed(Fields fields, String line) {
    var passed = new Event.Passed(Event.Stamp.of(fields), fields, line);
    passed.tries();
    passed.discarded();
    passed.corpus();
    passed.seed();
    passed.profile();
    passed.durationMs();
    if (fields.object("statistics").isEmpty()) {
      throw new IllegalArgumentException("its statistics isn't an object");
    }
    passed.targets();
    passed.howSure();
    passed.model();
    passed.outcomes();
    return passed;
  }

  private static Event.Failed failed(Fields fields, String line) {
    var failed = new Event.Failed(Event.Stamp.of(fields), fields, line);
    failed.example();
    failed.tries();
    failed.discarded();
    failed.shrinkSteps();
    failed.shrunk();
    failed.flaky();
    failed.input();
    failed.location();
    failed.durationMs();
    failed.rendered();
    return failed;
  }

  private static Event.Inconclusive inconclusive(Fields fields, String line) {
    var inconclusive = new Event.Inconclusive(Event.Stamp.of(fields), fields, line);
    inconclusive.why();
    inconclusive.names();
    inconclusive.tries();
    inconclusive.discarded();
    inconclusive.seed();
    inconclusive.durationMs();
    inconclusive.rendered();
    return inconclusive;
  }

  static Map<String, Long> sorted(Map<String, Long> counts) {
    var sorted = new TreeMap<String, Long>(BY_CODE_POINT);
    sorted.putAll(counts);
    return sorted;
  }

  static Map<String, Double> scores(Fields targets) {
    var sorted = new TreeMap<String, Double>(BY_CODE_POINT);
    targets
        .map()
        .keySet()
        .forEach(
            label -> sorted.put(String.valueOf(label), targets.decimal(String.valueOf(label))));
    return sorted;
  }

  static Event.Model model(Fields model) {
    return new Event.Model(
        model.needed("name"), model.text("version"), model.needed("kind"), model.strings("proved"));
  }

  static Event.Incomplete incomplete(Fields label) {
    return new Event.Incomplete(
        label.needed("label"),
        label.whole("held"),
        label.whole("tries"),
        label.decimal("needs"),
        label.needed("leans"),
        label.decimal("chance"),
        label.decimal("certainty"));
  }

  static Event.Outcome outcome(Fields outcome) {
    return new Event.Outcome(
        outcome.needed("name"),
        outcome.text("about"),
        outcome.whole("count"),
        outcome.text("unreachable"),
        outcome.text("smallest"));
  }
}
