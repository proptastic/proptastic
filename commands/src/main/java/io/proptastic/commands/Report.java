package io.proptastic.commands;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * What a run found, from the events it wrote alone, never from the build's output: each property by
 * the manifest's id, and what's known of the run around them. {@code run} fills it in as it goes;
 * the summary, the formats and the reports are written from it.
 */
public final class Report {
  /** A property that passed, by its id. */
  public record Pass(String id, Event.Passed event) {}

  /** A property that failed, by its id. */
  public record Fail(String id, Event.Failed event) {}

  /** A property that failed though no input broke its check, by its id. */
  public record Inconclusive(String id, Event.Inconclusive event) {}

  final List<Pass> passed = new ArrayList<>();
  final List<Fail> failed = new ArrayList<>();
  final List<Inconclusive> inconclusive = new ArrayList<>();

  /** The properties chosen that wrote no event. */
  final List<String> missing = new ArrayList<>();

  /** What the person should know of the run beyond its properties. */
  final List<String> warnings = new ArrayList<>();

  /** The settings asked for that the build, or a chain, beat. */
  final List<Overridden> overridden = new ArrayList<>();

  /** The properties a later run registered, by id: added since the manifest was written. */
  final List<String> added = new ArrayList<>();

  /** The run's events, each line as the library wrote it, in order. */
  final List<String> lines = new ArrayList<>();

  /** Each property's event this run, as the library wrote it, by id. */
  final Map<String, String> events = new LinkedHashMap<>();

  /** The properties chosen, by id, for {@code run-started}. */
  final List<String> chosen = new ArrayList<>();

  /** The reports written, as typed from where the command runs. */
  final List<String> reports = new ArrayList<>();

  /** On a first run, how many properties the manifests have now. */
  Optional<Long> registered = Optional.empty();

  /** The build's command, as the person would type it. */
  String ran = "";

  /** The project's directory and the host's name, {@code gradle} or {@code maven}. */
  String project = "";

  String host = "";

  /** How long the run took, and when it started, as the events write a moment. */
  long durationMs;

  String started = "";

  /** What {@code fuzz} searched, for the report's {@code fuzz}; none on {@code run}. */
  Optional<Map<String, @Nullable Object>> fuzz = Optional.empty();

  /** The build's command, as the person would type it. */
  public void setRan(String ran) {
    this.ran = ran;
  }

  /** The project's directory, and the host's name, {@code gradle} or {@code maven}. */
  public void setProject(String project, String host) {
    this.project = project;
    this.host = host;
  }

  /** When the build started, as the events write a moment, and how long the run took. */
  public void setStarted(String started, long durationMs) {
    this.started = started;
    this.durationMs = durationMs;
  }

  /** How many properties failed, with a counterexample or without. */
  int failures() {
    return failed.size() + inconclusive.size();
  }

  /** What each failure printed, one after another, for a token none of them holds. */
  String printed() {
    var printed = new StringBuilder();
    failed.forEach(fail -> printed.append(fail.event().rendered()));
    inconclusive.forEach(ended -> printed.append(ended.event().rendered()));
    return printed.toString();
  }

  /** Puts the run's event of the property {@code id}: a pass, a failure, or none at all. */
  void sort(String id, Optional<Event> event) {
    if (event.orElse(null) instanceof Event.Passed passed) {
      events.put(id, passed.line());
      this.passed.add(new Pass(id, passed));
      lines.add(passed.line());
    } else if (event.orElse(null) instanceof Event.Failed failure) {
      events.put(id, failure.line());
      failed.add(new Fail(id, failure));
      lines.add(failure.line());
    } else if (event.orElse(null) instanceof Event.Inconclusive ended) {
      events.put(id, ended.line());
      inconclusive.add(new Inconclusive(id, ended));
      lines.add(ended.line());
    } else {
      missing.add(id);
    }
  }
}
