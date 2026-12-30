package io.proptastic.core;

import io.proptastic.Internal;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
 * and the line is the plugin's.
 */
@Internal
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
   * the CLI's or a plugin's, else before the host's command in the seed's variable; and the
   * settings that shaped the run, as the process's environment set them.
   */
  public static String rerun(String command, String seed) {
    return rerun(command, seed, System.getenv());
  }

  /**
   * The settings a seed reproduces a failure only under, in the order a rerun line writes them: the
   * tries and the profile, which the CLI and the plugins take as options, then {@code require}'s
   * two, which they don't (decision 142).
   */
  private static final List<Setting> SHAPING =
      List.of(Setting.TRIES, Setting.PROFILE, Setting.CERTAINTY, Setting.INCOMPLETE);

  /** The settings among {@link #SHAPING} that a command's options carry. */
  private static final Map<Setting, String> OPTIONS =
      Map.of(Setting.TRIES, "tries", Setting.PROFILE, "profile");

  /** A value the shell takes as typed; anything else is quoted. */
  private static final Pattern PLAIN = Pattern.compile("[A-Za-z0-9._+-]+");

  /**
   * {@link #rerun(String, String)}, {@code environment} for the process's: each of {@link #SHAPING}
   * it sets is kept, an option where the command takes one, else a variable. A setting a build file
   * gives as a system property isn't, as the rerun runs that build again.
   */
  static String rerun(String command, String seed, Map<String, String> environment) {
    var variables = new StringBuilder();
    var options = new StringBuilder();
    var prefix = optionPrefix(command);
    for (var setting : SHAPING) {
      var said = environment.get(setting.env());
      if (said == null || said.isBlank()) {
        continue;
      }
      var value = shell(setting == Setting.PROFILE ? said.strip().toLowerCase(Locale.ROOT) : said);
      var option = OPTIONS.get(setting);
      if (prefix.isPresent() && option != null) {
        options.append(' ').append(prefix.get()).append(option).append('=').append(value);
      } else {
        variables.append(setting.env()).append('=').append(value).append(' ');
      }
    }
    if (prefix.isPresent()) {
      return variables + command + " " + prefix.get() + "seed=" + seed + options;
    }
    return Settings.SEED_ENV + "=" + seed + " " + variables + command;
  }

  /**
   * The replay line: {@code command} with {@code token}, as an option of the CLI's or a plugin's,
   * else before the host's command in {@code PROPTASTIC_REPLAY}. No other setting is kept, as the
   * input is whole in the token. Where no command is known, the variable alone.
   */
  public static String replay(Optional<String> command, String token) {
    var variable = Setting.REPLAY.env() + "=" + token;
    if (command.isEmpty()) {
      return variable;
    }
    var known = command.get();
    return optionPrefix(known)
        .map(prefix -> known + " " + prefix + "replay=" + token)
        .orElse(variable + " " + known);
  }

  /**
   * How {@code command} takes an option: {@code --} for the CLI's, {@code -Pproptastic.} or {@code
   * -Dproptastic.} for a plugin's; none for a host's own, which takes settings as variables.
   */
  private static Optional<String> optionPrefix(String command) {
    if (command.startsWith(CLI + " ")) {
      return Optional.of("--");
    }
    for (var prefix : new String[] {"-Pproptastic.", "-Dproptastic."}) {
      if (command.contains(" " + prefix + "only=")) {
        return Optional.of(prefix);
      }
    }
    return Optional.empty();
  }

  /** {@code value} stripped, as the shell reads it: as typed when plain, else in single quotes. */
  private static String shell(String value) {
    var stripped = value.strip();
    return PLAIN.matcher(stripped).matches()
        ? stripped
        : "'" + stripped.replace("'", "'\\''") + "'";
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
    var type = caller.running();
    var pkg = type.getPackageName();
    var simple = pkg.isEmpty() ? type.getName() : type.getName().substring(pkg.length() + 1);
    if (System.getProperty("org.gradle.test.worker") != null) {
      var test = caller.selector().map(selector -> simple + "." + selector).orElse(simple);
      var task = task(System.getProperty("org.gradle.internal.worker.tmpdir")).orElse("test");
      var gradle = gradle(Path.of("").toAbsolutePath(), task);
      return Optional.of(Plain.format("%s --tests '%s'", gradle, test));
    }
    if (System.getProperty("surefire.real.class.path") != null
        || System.getProperty("surefire.test.class.path") != null) {
      var maven = Files.exists(Path.of("mvnw")) ? "./mvnw" : "mvn";
      var test = caller.selector().map(selector -> simple + "#" + selector).orElse(simple);
      return Optional.of(
          maven(maven, test, failsafe(System.getProperty("surefire.test.class.path", ""))));
    }
    return Optional.empty();
  }

  /**
   * Maven running {@code test} again: under Surefire, {@code test} with {@code -Dtest}; under
   * Failsafe, {@code verify} with {@code -Dit.test}, and {@code -Dtest=none} so that none of
   * Surefire's unit tests runs first, as a failing one would stop the build before Failsafe's.
   */
  static String maven(String maven, String test, boolean failsafe) {
    return failsafe
        ? Plain.format(
            "%s verify -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false -Dit.test='%s'",
            maven, test)
        : Plain.format("%s test -Dtest='%s'", maven, test);
  }

  /**
   * Gradle running {@code task} for the project in {@code directory}, as typed at the build's root,
   * the nearest folder up with a settings file: the wrapper when the root has one, and the
   * project's path before the task when it isn't the root, {@code ./gradlew :api:test}. A project
   * the settings give a directory of its own, {@code project(":api").projectDir = file("web")}, is
   * named by its path; any other by its folders, as Gradle names an included one.
   */
  static String gradle(Path directory, String task) {
    var root = settingsRoot(directory).orElse(directory);
    var gradle = Files.exists(root.resolve("gradlew")) ? "./gradlew" : "gradle";
    var relative = root.relativize(directory).toString().replace(File.separatorChar, '/');
    if (relative.isEmpty()) {
      return gradle + " " + task;
    }
    var path = declaredPath(root, relative).orElse(":" + relative.replace('/', ':'));
    return gradle + " " + path + ":" + task;
  }

  /** The settings file's names, Kotlin's first. */
  private static final List<String> SETTINGS = List.of("settings.gradle.kts", "settings.gradle");

  /** The nearest folder from {@code directory} up that holds a settings file. */
  private static Optional<Path> settingsRoot(Path directory) {
    for (Path folder = directory; folder != null; folder = folder.getParent()) {
      for (var name : SETTINGS) {
        if (Files.isRegularFile(folder.resolve(name))) {
          return Optional.of(folder);
        }
      }
    }
    return Optional.empty();
  }

  /**
   * {@code project(":name").projectDir = file("dir")}, or {@code new File(settingsDir, 'dir')}, in
   * Kotlin or Groovy.
   */
  private static final Pattern PROJECT_DIR =
      Pattern.compile(
          "project\\(\\s*[\"'](?<path>:[^\"']+)[\"']\\s*\\)\\.projectDir\\s*=\\s*"
              + "(?<make>file|new\\s+File)\\(\\s*(?:(?<base>settingsDir|rootDir)\\s*,\\s*)?"
              + "[\"'](?<dir>[^\"']+)[\"']\\s*\\)");

  /** The path the root's settings give the project in {@code relative}, if they give one. */
  private static Optional<String> declaredPath(Path root, String relative) {
    var folder = Path.of(relative).normalize();
    for (var name : SETTINGS) {
      var settings = root.resolve(name);
      if (Files.isRegularFile(settings)) {
        var declared = PROJECT_DIR.matcher(read(settings));
        while (declared.find()) {
          if (Path.of(declared.group("dir")).normalize().equals(folder)) {
            return Optional.of(declared.group("path"));
          }
        }
      }
    }
    return Optional.empty();
  }

  /**
   * {@code file}'s text, or none when it can't be read: the project is then named by its folders.
   */
  private static String read(Path file) {
    try {
      return Files.readString(file, StandardCharsets.UTF_8);
    } catch (IOException e) {
      return "";
    }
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
