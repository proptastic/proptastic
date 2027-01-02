package io.proptastic.maven;

import io.proptastic.commands.Failure;
import io.proptastic.commands.Run;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * A goal as the build begins: what it set up before the build, the tests it has run and their
 * variables, then its answer once they have; and what it says, and undoes, when the build stops or
 * fails before it could answer (decision 102).
 */
abstract class Command {
  /** Where a module keeps its goal's command, as the extension set it up. */
  static final String KEY = "io.proptastic.command";

  final Build build;
  private final AtomicBoolean answered = new AtomicBoolean();

  Command(Build build) {
    this.build = build;
  }

  /** The command {@code goal} names, set up for {@code build}'s module. */
  static Command of(String goal, Build build) {
    return switch (goal) {
      case "run" -> new RunCommand(build);
      case "fuzz" -> new FuzzCommand(build);
      case "explain" -> new ExplainCommand(build);
      case "example" -> new ExampleCommand(build);
      case "corpus" -> new CorpusCommand(build);
      case "doctor" -> new DoctorCommand(build);
      default ->
          throw Failure.Code.UNKNOWN_COMMAND.with(
              "proptastic has no goal "
                  + goal
                  + ": its goals are run, fuzz, explain, example, corpus and doctor.");
    };
  }

  /** What the build's tests run before the answer. */
  Tests tests() {
    return Tests.NONE;
  }

  /** The variables the tests run with, beside the settings. */
  Map<String, String> variables() {
    return Map.of();
  }

  /** The answer, once the build has run the tests: the goal's own, from then on. */
  final Run.Answer answered() {
    answered.set(true);
    try {
      return answer();
    } catch (Failure failure) {
      return new Run.Answer("", failure.rendered(), failure.code().exit());
    }
  }

  /**
   * The answer as the goal takes it: what goes to stdout, what to stderr, and the exit. In JDK
   * types alone, as Maven may load the goal's classes apart from the extension's.
   */
  final Supplier<List<Object>> handed() {
    return () -> {
      var answer = answered();
      return List.of(answer.stdout(), answer.stderr(), answer.exit());
    };
  }

  abstract Run.Answer answer();

  /**
   * What it says, and undoes, when the build stops, {@code cancelled}, or fails before the answer;
   * nothing once it has answered.
   */
  final String unanswered(boolean cancelled) {
    return answered.getAndSet(true) ? "" : left(cancelled);
  }

  String left(boolean cancelled) {
    return "";
  }

  /** What a goal says before the build: on stdout, as the CLI says it on stderr. */
  static void say(String line) {
    System.out.println(line.stripTrailing());
  }
}
