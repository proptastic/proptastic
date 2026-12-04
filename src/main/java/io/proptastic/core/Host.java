package io.proptastic.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * The build tool running the tests, sniffed from the test JVM, so a failure can print the exact
 * command that runs this one test again: a Gradle test worker, under the task it runs for (a
 * worker's work directory is {@code build/tmp/<task>/work}), or Maven's Surefire, or its Failsafe,
 * which runs the project's jar rather than its classes. Otherwise there's no rerun line, only the
 * seed. When the CLI started the build, {@code PROPTASTIC_COMMANDS=proptastic}, the line is the
 * CLI's, whatever the host; when a build plugin did, {@code PROPTASTIC_COMMANDS} is its command
 * that runs properties, ending in its option prefix, {@code ./gradlew proptasticRun -Pproptastic.},
 * and the line is the plugin's (decision 102).
 */
public final class Host {
  private Host() {}

  /** The CLI, which sets {@code PROPTASTIC_COMMANDS} to its name on every build it starts. */
  public static final String CLI = "proptastic";

  /** A plugin's command that runs properties, and the prefix its options take. */
  private static final Pattern PLUGIN =
      Pattern.compile("(?<command>\\S.* )(?<prefix>-[PD]proptastic\\.)");

  /** The command that runs {@code caller}'s test alone, without the seed. */
  public static Optional<String> command(Caller caller) {
    return command(caller, Setting.COMMANDS.value());
  }

  /**
   * {@link #command(Caller)}, {@code commands} being what {@code PROPTASTIC_COMMANDS} says: the
   * CLI's {@code proptastic run --only='<id>'} when it's {@code proptastic}; a plugin's {@code
   * ./gradlew proptasticRun -Pproptastic.only='<id>'} when it's the plugin's command and its option
   * prefix; else the host's own.
   */
  static Optional<String> command(Caller caller, @Nullable String commands) {
    if (CLI.equals(commands)) {
      return Optional.of(Plain.format("%s run --only='%s'", CLI, caller.id()));
    }
    if (commands != null && PLUGIN.matcher(commands).matches()) {
      return Optional.of(Plain.format("%sonly='%s'", commands, caller.id()));
    }
    return hosts(caller);
  }

  /**
   * The rerun line: {@code command} with {@code seed}, {@code 0x} and hex digits, as an option of
   * the CLI's or a plugin's, else before the host's command in the seed's variable.
   */
  public static String rerun(String command, String seed) {
    if (command.startsWith(CLI + " ")) {
      return command + " --seed=" + seed;
    }
    for (var prefix : new String[] {"-Pproptastic.", "-Dproptastic."}) {
      if (command.contains(" " + prefix + "only=")) {
        return command + " " + prefix + "seed=" + seed;
      }
    }
    return Settings.SEED_ENV + "=" + seed + " " + command;
  }

  /**
   * The host's task that runs this test JVM's tests, as the CLI runs it again: a Gradle test task's
   * name, {@code test} or {@code docsTest}; Maven's {@code test} under Surefire, or {@code verify}
   * under Failsafe. None where proptastic doesn't know the host.
   */
  public static Optional<String> task() {
    if (System.getProperty("org.gradle.test.worker") != null) {
      return Optional.of(
          task(System.getProperty("org.gradle.internal.worker.tmpdir")).orElse("test"));
    }
    if (System.getProperty("surefire.real.class.path") != null
        || System.getProperty("surefire.test.class.path") != null) {
      return Optional.of(
          failsafe(System.getProperty("surefire.test.class.path", "")) ? "verify" : "test");
    }
    return Optional.empty();
  }

  /** The host's own command for {@code caller}'s test, if proptastic knows the host. */
  private static Optional<String> hosts(Caller caller) {
    var type = caller.type();
    var pkg = type.getPackageName();
    var simple = pkg.isEmpty() ? type.getName() : type.getName().substring(pkg.length() + 1);
    if (System.getProperty("org.gradle.test.worker") != null) {
      var gradle = Files.exists(Path.of("gradlew")) ? "./gradlew" : "gradle";
      var test = caller.selector().map(selector -> simple + "." + selector).orElse(simple);
      var task = task(System.getProperty("org.gradle.internal.worker.tmpdir")).orElse("test");
      return Optional.of(Plain.format("%s %s --tests '%s'", gradle, task, test));
    }
    if (System.getProperty("surefire.real.class.path") != null
        || System.getProperty("surefire.test.class.path") != null) {
      var maven = Files.exists(Path.of("mvnw")) ? "./mvnw" : "mvn";
      var test = caller.selector().map(selector -> simple + "#" + selector).orElse(simple);
      return Optional.of(
          failsafe(System.getProperty("surefire.test.class.path", ""))
              ? Plain.format("%s verify -Dit.test='%s'", maven, test)
              : Plain.format("%s test -Dtest='%s'", maven, test));
    }
    return Optional.empty();
  }

  /**
   * The Gradle task a test worker runs for, from its work directory, {@code
   * build/tmp/docsTest/work}: none when it isn't one.
   */
  static Optional<String> task(@Nullable String workDirectory) {
    if (workDirectory == null) {
      return Optional.empty();
    }
    // build/tmp/<task>/work: the work directory's name, its task's, and the one above that
    var names = new ArrayList<String>();
    for (var name : Path.of(workDirectory)) {
      names.add(name.toString());
    }
    int last = names.size() - 1;
    boolean worker =
        last >= 2 && names.get(last).equals("work") && names.get(last - 2).equals("tmp");
    return worker ? Optional.of(names.get(last - 1)) : Optional.empty();
  }

  /**
   * Whether Maven's Failsafe runs the tests, not Surefire: both start the same booter, but Failsafe
   * puts the project's jar on the test class path, after its test classes, where Surefire puts its
   * classes directory.
   */
  static boolean failsafe(String testClassPath) {
    var separator = java.io.File.pathSeparator;
    int first = testClassPath.indexOf(separator);
    if (first < 0) {
      return false;
    }
    int second = testClassPath.indexOf(separator, first + 1);
    var tested =
        second < 0
            ? testClassPath.substring(first + 1)
            : testClassPath.substring(first + 1, second);
    return tested.endsWith(".jar");
  }
}
