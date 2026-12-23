package io.proptastic.commands;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * The coverage-guided search, as proptastic-rs's {@code fuzz/guided.rs} runs it: fuzz's worker
 * (decision 70), started on the tests' own class path and JVM with the agent adding coverage to
 * {@code --cover}'s packages, as Java's {@code search} binding (E21) has it:
 *
 * <pre>{@code
 * <test JDK>/bin/java -javaagent:<agent jar>=<packages>;points,coverage \
 *   -cp <test class path>:<fuzz jar> io.proptastic.fuzz.Worker --dir=<proptastic directory>
 * }</pre>
 *
 * <p>A plugin's worker and agent jars are its own version's (decision 102). The worker speaks
 * protocol 1 ({@link Worker}); {@code --workers=N} runs N workers at once, each on its own share of
 * the properties ({@link Slots}). Anything that keeps the worker from starting is said as why, and
 * the plugin runs the build in rounds instead.
 */
public final class Guided {
  private Guided() {}

  /** The first JDK the agent runs on. */
  public static final int AGENT_JDK = 24;

  /** Why the worker can't search, said as the CLI says it: the first line's why. */
  public static final class NotReady extends RuntimeException {
    private static final long serialVersionUID = 1L;

    /** A worker that can't search, for the reason {@code why}, as the first line says it. */
    public NotReady(String why) {
      super(why);
    }

    /** Why, as the first line says it. */
    public String why() {
      return String.valueOf(getMessage());
    }
  }

  /**
   * What a test task runs its tests on: the JVM, its JDK's feature version when it's known, and the
   * class path.
   */
  public record Tests(Path java, Optional<Integer> jdk, List<Path> classpath) {}

  /** The worker's jars, and their version. */
  public record Jars(Path agent, Path fuzz, String version) {
    /**
     * The worker and agent this jar carries, its own version's, written into {@code dir} as {@code
     * proptastic-agent-<version>.jar} and {@code proptastic-fuzz-<version>.jar}.
     */
    public static Jars of(Path dir) {
      var version = Optional.ofNullable(Guided.class.getPackage().getImplementationVersion());
      var named = version.orElse("dev");
      return new Jars(
          written("proptastic-agent", named, dir), written("proptastic-fuzz", named, dir), named);
    }

    private static Path written(String artifact, String version, Path dir) {
      var file = dir.resolve(artifact + "-" + version + ".jar");
      try (InputStream jar = Guided.class.getResourceAsStream("worker/" + artifact + ".jar")) {
        if (jar == null) {
          throw new NotReady(artifact + " isn't in proptastic-commands' jar");
        }
        Files.createDirectories(dir);
        Files.copy(jar, file, StandardCopyOption.REPLACE_EXISTING);
        return file;
      } catch (IOException e) {
        throw new NotReady("couldn't write " + file + ": " + e.getMessage());
      }
    }
  }

  /**
   * The properties of one module's test task, and the worker command they run under.
   *
   * @param command the worker's command
   * @param shown the same as a person reads it
   * @param on what it runs on, as the first line says it: {@code proptastic-fuzz 0.1.0 on JDK 25}
   * @param variables the variables the worker's tests run with
   */
  public record Group(
      Module module,
      Optional<String> task,
      List<String> command,
      String shown,
      String on,
      Map<String, String> variables) {}

  /**
   * The worker command for {@code module}'s test task {@code task}, on {@code tests}, counting
   * branches in {@code cover}; why not, when the agent can't run there.
   */
  public static Group group(Module module, Optional<String> task, Tests tests, Setup setup) {
    var jdk = tests.jdk();
    if (jdk.isPresent() && jdk.get() < AGENT_JDK) {
      throw new NotReady("the test JDK is " + jdk.get() + ", and the agent needs " + AGENT_JDK);
    }
    var jars = setup.jars();
    var java = tests.java().toString();
    var shown =
        java
            + " -javaagent:"
            + jars.agent().getFileName()
            + "="
            + setup.cover()
            + ";points,coverage -cp <test class path>:"
            + jars.fuzz().getFileName()
            + " io.proptastic.fuzz.Worker";
    var on =
        "proptastic-fuzz " + jars.version() + jdk.map(feature -> " on JDK " + feature).orElse("");
    return new Group(module, task, command(module, tests, setup), shown, on, setup.variables());
  }

  private static List<String> command(Module module, Tests tests, Setup setup) {
    var classpath = new ArrayList<String>();
    tests.classpath().forEach(path -> classpath.add(path.toString()));
    classpath.add(setup.jars().fuzz().toString());
    return List.of(
        tests.java().toString(),
        "-javaagent:" + setup.jars().agent() + "=" + setup.cover() + ";points,coverage",
        "-cp",
        String.join(File.pathSeparator, classpath),
        "io.proptastic.fuzz.Worker",
        "--dir=" + module.files());
  }

  /**
   * What every group's worker is started with: the jars, the packages it counts branches in, and
   * the variables its tests run with, as {@link Fuzz#variables} gives them.
   */
  public record Setup(Jars jars, String cover, Map<String, String> variables) {}

  /** The workers fuzz can start, and the first, started, which said it's ready. */
  public static final class Ready {
    final List<Group> groups;
    final Worker first;

    private Ready(List<Group> groups, Worker first) {
      this.groups = groups;
      this.first = first;
    }

    /** Ends the first worker, when the search won't run after all. */
    public void halt() {
      first.halt();
    }
  }

  /**
   * Starts the first worker, once every group's command is known, {@code groupFor} making the group
   * of a module's test task: why not, as a {@link NotReady}, when it can't.
   */
  public static Ready ready(Fuzz.Plan plan, BiFunction<Module, Optional<String>, Group> groupFor) {
    var groups = new ArrayList<Group>();
    for (var each : plan.chosen()) {
      var module = each.module();
      var task = each.property().task();
      if (groups.stream().noneMatch(group -> sameGroup(group, module, task))) {
        groups.add(groupFor.apply(module, task));
      }
    }
    return new Ready(groups, Worker.start(groups.get(0), 0));
  }

  static boolean sameGroup(Group group, Module module, Optional<String> task) {
    return group.module().equals(module) && group.task().equals(task);
  }

  /**
   * Searches {@code plan}'s properties with {@code ready}'s workers, saying its first lines and how
   * it goes to {@code say}, until done, or until the thread is interrupted, as a build tool stops a
   * task; then each worker is told to stop, and says what it searched.
   */
  public static Searched search(Fuzz.Plan plan, Ready ready, Live live, Consumer<String> say) {
    int workers = Math.max(1, Math.min(plan.workers(), plan.chosen().size()));
    say.accept(
        "fuzz: coverage-guided, counting branches in "
            + plan.cover()
            + ": "
            + workers
            + (workers == 1 ? " worker, " : " workers, ")
            + ready.groups.get(0).on()
            + " · seed "
            + plan.seedShown());
    say.accept(Searching.guided(plan, workers).line());
    return new Slots(plan, ready, workers).search(live);
  }
}
