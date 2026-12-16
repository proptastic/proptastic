package io.proptastic;

import io.proptastic.core.Events;
import io.proptastic.core.Json;
import io.proptastic.core.Plain;
import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * A model the code follows, from {@code lean(…)} or {@code command(…)}: a process that says, for
 * each try's values, what the code should answer, and which of the model's outcomes that is. It
 * speaks one JSON line per line: first {@code {"model": "Trading.reserve", "outcomes": [{"name":
 * "approved", "about": "…"}, …], "proved": ["reserve_keeps_within"], "version": "0.1.0"}}, then,
 * for each line of values in, {@code {"outcome": "approved", "answer": …}} out. {@code version} is
 * optional: without it, a Lean model's is its Lake package's, or a hash of its sources.
 */
public final class Model {
  private final String kind;
  private final List<String> command;
  private final Optional<String> howToBuild;
  private final Supplier<Optional<String>> version;

  /** A Lean model's name, whose program a property is skipped without when it can't start. */
  private final Optional<String> lean;

  private Model(
      String kind,
      List<String> command,
      Optional<String> howToBuild,
      Supplier<Optional<String>> version,
      Optional<String> lean) {
    this.kind = kind;
    this.command = List.copyOf(command);
    this.howToBuild = howToBuild;
    this.version = version;
    this.lean = lean;
  }

  /**
   * A Lake project's executable, {@code lean(Path.of("lean"), "trading-oracle", "TradingOracle")}:
   * {@code name} is what a skip calls it when the program can't start.
   */
  static Model lean(Path project, String executable, String name) {
    var built = project.resolve(".lake/build/bin").resolve(executable);
    return new Model(
        "Lean",
        List.of(built.toString()),
        Optional.of("run `lake build` in " + project),
        () -> ModelVersion.lake(project),
        Optional.of(name));
  }

  /**
   * The program Lake builds for a model: {@code Trading} is {@code trading}, {@code TradingDesk}
   * {@code trading-desk}, as {@code lake new} names an executable.
   */
  static String executableFor(String name) {
    return name.replaceAll("(?<lower>[a-z0-9])(?=[A-Z])", "${lower}-").toLowerCase(Locale.ROOT);
  }

  /** Any executable speaking the protocol, with its arguments. */
  static Model command(String... command) {
    if (command.length == 0) {
      throw new IllegalArgumentException("command(…) needs the executable to run");
    }
    return new Model(
        "command", Arrays.asList(command), Optional.empty(), Optional::empty, Optional.empty());
  }

  /**
   * A Java class's {@code main} as a model, run with the tests' own Java and class path: {@code
   * java(LeapYearModel.class)}, no {@code java -cp …} to write.
   */
  static Model java(Class<?> main, String... arguments) {
    var command = new ArrayList<String>();
    command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
    command.addAll(List.of("-cp", System.getProperty("java.class.path"), main.getName()));
    command.addAll(Arrays.asList(arguments));
    return new Model("Java", command, Optional.empty(), Optional::empty, Optional.empty());
  }

  /**
   * One of a model's outcomes, and what it means: {@code outcome("leap", "divisible by 4, not by
   * 100 unless by 400")}. A model names every outcome it can give, and a pass needs each to come
   * up.
   */
  public record Outcome(String name, String about) {}

  /**
   * A model's answer to one try: which of its outcomes it is, and what the code should answer,
   * written as the code's answer is (decision 33): {@code answer("leap", true)}.
   */
  public record Answer(String outcome, @Nullable Object value) {}

  /** One of a model's outcomes, and what it means. */
  public static Outcome outcome(String name, String about) {
    return new Outcome(name, about);
  }

  /** A model's answer to one try: its outcome, and what the code should answer. */
  public static Answer answer(String outcome, @Nullable Object value) {
    return new Answer(outcome, value);
  }

  /**
   * Serves a model written in Java, from its {@code main}: says its name and outcomes, then answers
   * each try's values, read from standard input as JSON (whole numbers as {@code Long}, past 64
   * bits {@code BigInteger}; records and maps as {@code Map}s; lists, sets and arrays as {@code
   * List}s), until the property is done. A test follows it with {@code java(TheModel.class)}:
   *
   * <pre>{@code
   * public static void main(String[] arguments) {
   *   Model.serve("LeapYear", List.of(outcome("leap", "…"), outcome("common", "…")), values -> {
   *     long year = (Long) values.get(0);
   *     boolean leap = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0);
   *     return answer(leap ? "leap" : "common", leap);
   *   });
   * }
   * }</pre>
   *
   * An answer that throws is said as the model's error, which fails the property.
   */
  public static void serve(
      String name, List<Outcome> outcomes, Function<List<@Nullable Object>, Answer> answer) {
    var in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
    new Serving(name, outcomes, answer)
        .serve(in, new PrintStream(System.out, true, StandardCharsets.UTF_8));
  }

  /**
   * The model, started: once for a property's every try. A Lean model whose program can't start is
   * {@link Unavailable} where {@code PROPTASTIC_MODEL_UNAVAILABLE_SKIP} skips it (decision 179).
   */
  Running start() {
    Process process;
    try {
      process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start();
    } catch (IOException e) {
      if (lean.isPresent() && Settings.modelUnavailableSkips()) {
        throw new Unavailable(lean.get(), command.get(0), howToBuild.orElse(""), e);
      }
      throw new IllegalStateException(
          "couldn't start the model "
              + String.join(" ", command)
              + howToBuild.map(how -> ": " + how).orElse(""),
          e);
    }
    return new Running(kind, process, version);
  }

  /**
   * A Lean model whose program can't start, as Lean isn't installed or {@code lake build} hasn't
   * run: the property is skipped, saying so (decision 179).
   */
  static final class Unavailable extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final String name;
    private final String program;
    private final String howToBuild;

    Unavailable(String name, String program, String howToBuild, IOException cause) {
      super("couldn't start the Lean model " + name + ", " + program, cause);
      this.name = name;
      this.program = program;
      this.howToBuild = howToBuild;
    }

    /** The line a skip says for {@code test}, naming the model and how to build it. */
    String line(String test) {
      return Plain.format(
          "proptastic: %s skipped: couldn't start the Lean model %s, %s: %s, or set %s=off to fail"
              + " instead",
          test, name, program, howToBuild, Setting.MODEL_UNAVAILABLE_SKIP.env());
    }
  }

  /** A running model: its name and version, its outcomes, what it proved, and its answers. */
  static final class Running implements AutoCloseable {
    final String kind;
    final String name;
    final Optional<String> version;
    final List<Outcome> outcomes = new ArrayList<>();
    final List<String> proved = new ArrayList<>();
    private final Process process;
    private final BufferedWriter toModel;
    private final BufferedReader fromModel;

    @SuppressWarnings("unchecked")
    private Running(String kind, Process process, Supplier<Optional<String>> version) {
      this.kind = kind;
      this.process = process;
      this.toModel =
          new BufferedWriter(
              new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
      this.fromModel =
          new BufferedReader(
              new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
      var hello = object(line(), "its first line, naming the model and its outcomes");
      this.name = String.valueOf(hello.get("model"));
      var given = hello.get("version");
      this.version = given == null ? version.get() : Optional.of(String.valueOf(given));
      for (var outcome : (List<Object>) hello.getOrDefault("outcomes", List.of())) {
        var said = (Map<String, Object>) outcome;
        outcomes.add(
            new Outcome(String.valueOf(said.get("name")), String.valueOf(said.get("about"))));
      }
      ((List<Object>) hello.getOrDefault("proved", List.of()))
          .forEach(theorem -> proved.add(String.valueOf(theorem)));
    }

    /** The model's answer for {@code values}, a try's draws in order. */
    Answer ask(Object[] values) {
      var plain = new ArrayList<@Nullable Object>();
      for (var value : values) {
        plain.add(Json.plain(value));
      }
      try {
        toModel.write(Events.json(plain));
        toModel.newLine();
        toModel.flush();
      } catch (IOException e) {
        throw new UncheckedIOException("the model " + name + " stopped", e);
      }
      var answer = object(line(), "an answer");
      if (answer.containsKey("error")) {
        throw new IllegalStateException("the model " + name + " said: " + answer.get("error"));
      }
      return new Answer(String.valueOf(answer.get("outcome")), answer.get("answer"));
    }

    private String line() {
      try {
        var line = fromModel.readLine();
        if (line == null) {
          throw new IllegalStateException("the model stopped without a word");
        }
        return line;
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(String line, String what) {
      if (!(Json.read(line) instanceof Map<?, ?> map)) {
        throw new IllegalStateException("the model's " + what + " isn't a JSON object: " + line);
      }
      return (Map<String, Object>) map;
    }

    @Override
    public void close() {
      process.destroy();
    }
  }
}
