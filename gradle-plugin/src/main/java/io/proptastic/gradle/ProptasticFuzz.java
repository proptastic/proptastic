package io.proptastic.gradle;

import io.proptastic.commands.Failure;
import io.proptastic.commands.Fuzz;
import io.proptastic.commands.Guided;
import io.proptastic.commands.Live;
import io.proptastic.commands.Module;
import io.proptastic.commands.Report;
import io.proptastic.commands.Rounds;
import io.proptastic.commands.Run;
import io.proptastic.commands.Searched;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.testing.Test;
import org.gradle.work.DisableCachingByDefault;
import org.jspecify.annotations.Nullable;

/**
 * {@code proptasticFuzz}: a search for a counterexample for as long as {@code -Pproptastic.for}
 * gives, the corpus first, as {@code proptastic fuzz} searches (decisions 56, 70 and 102). On a
 * test JDK of 24 or later it starts fuzz's worker, the plugin's own version, on the test task's
 * class path and JDK with the agent, and the test tasks don't run; below it, the test tasks run the
 * properties in a round with a fresh seed, and the search says it isn't coverage-guided, and why.
 * What a search keeps, {@code .proptastic/fuzz/}, is the task's output.
 */
@DisableCachingByDefault(because = "it searches for as long as it's given")
public abstract class ProptasticFuzz extends DefaultTask {
  private transient @Nullable Prepared prepared;

  /**
   * What the search was set up with as the task graph was ready: guided, or why not; where; and the
   * round's command, as the person would type it.
   */
  private record Prepared(
      Fuzz fuzz,
      Fuzz.Plan plan,
      Optional<String> why,
      List<Test> tests,
      long began,
      Place place,
      Stopping stopping) {}

  /** Where the search runs: the project, its workers' groups, and the command typed. */
  private record Place(
      Run.Where where,
      String dir,
      BiFunction<Module, Optional<String>, Guided.Group> groups,
      String ran) {}

  static void register(Project project) {
    var fuzz =
        project
            .getTasks()
            .register("proptasticFuzz", ProptasticFuzz.class, task -> task.configure(project));
    project
        .getGradle()
        .getTaskGraph()
        .whenReady(graph -> {
          if (graph.hasTask(fuzz.get())) {
            fuzz.get().prepare(project);
          }
        });
  }

  private void configure(Project project) {
    setGroup("proptastic");
    setDescription(
        "Searches the properties for a counterexample, coverage-guided where the test JDK lets"
            + " it.");
    dependsOn(project.getTasks().withType(Test.class));
    getOutputs().dir(project.file(".proptastic/fuzz"));
    getOutputs().upToDateWhen(each -> false);
    notCompatibleWithConfigurationCache("it sets up the test tasks it runs");
  }

  private void prepare(Project project) {
    var options = Asked.of("fuzz", project.getProviders());
    var spelling = ProptasticRun.spelling(project);
    var said = ProptasticRun.Said.of(options, spelling);
    var environment = ProptasticCorpus.environment(project);
    var fuzz = new Fuzz(options, Asked.args("fuzz", options), said, environment);
    try {
      var plan = fuzz.plan(List.of(ProptasticRun.module(project)));
      io.proptastic.commands.Reports.asked(options);
      var groups = groups(project, fuzz, plan);
      var why = why(plan, groups);
      var tests = tests(project, fuzz, plan, why);
      var ran = spelling.command("fuzz", ProptasticRun.words(fuzz.args()));
      var dir = project.getProjectDir().getPath();
      var place = new Place(ProptasticRun.where(project), dir, groups, ran);
      var stopping = Stopping.of(project);
      prepared = new Prepared(fuzz, plan, why, tests, System.currentTimeMillis(), place, stopping);
      var rounds = prepared;
      stopping.set(why.isEmpty() ? () -> "" : () -> stopped(rounds));
    } catch (Failure failure) {
      throw new GradleException(failure.rendered().strip(), failure);
    }
  }

  /**
   * The test tasks the search runs: none when the worker searches, else those that run the
   * properties chosen, in a round, the first line said.
   */
  private List<Test> tests(Project project, Fuzz fuzz, Fuzz.Plan plan, Optional<String> why) {
    if (why.isEmpty()) {
      project.getTasks().withType(Test.class).configureEach(ProptasticFuzz::searchedInstead);
      return List.of();
    }
    fuzz.refuseFixedSeed(plan);
    say(fuzz, Rounds.first(plan, why.get()));
    say(fuzz, Rounds.searching(plan));
    var variables = Rounds.variables(plan, commands(project));
    return Forced.tests(project, new Run.Plan(plan.chosen(), plan.chosen()), variables);
  }

  private static void searchedInstead(Test test) {
    test.onlyIf("proptasticFuzz searches with its worker instead", task -> false);
  }

  /** Why the worker can't search here, as its first line said: none when it's ready. */
  private static Optional<String> why(
      Fuzz.Plan plan, BiFunction<Module, Optional<String>, Guided.Group> groups) {
    try {
      Guided.ready(plan, groups).halt();
      return Optional.empty();
    } catch (Guided.NotReady notReady) {
      return Optional.of(notReady.why());
    }
  }

  /** The worker command for each module's test task, its tests run with the tests' own settings. */
  private static BiFunction<Module, Optional<String>, Guided.Group> groups(
      Project project, Fuzz fuzz, Fuzz.Plan plan) {
    var variables = fuzz.variables(plan, commands(project));
    return (module, task) -> {
      var jars = Guided.Jars.of(module.files().resolve("fuzz"));
      return group(project, module, task, new Guided.Setup(jars, plan.cover(), variables));
    };
  }

  /** The worker command for {@code task}, on its JDK and class path. */
  private static Guided.Group group(
      Project project, Module module, Optional<String> task, Guided.Setup setup) {
    var name = task.orElse(Forced.TASK);
    var test = (Test) project.getTasks().findByName(name);
    if (test == null) {
      throw new Guided.NotReady("the build has no test task " + name);
    }
    var launcher = test.getJavaLauncher().get();
    var tests =
        new Guided.Tests(
            launcher.getExecutablePath().getAsFile().toPath(),
            Optional.of(launcher.getMetadata().getLanguageVersion().asInt()),
            test.getClasspath().getFiles().stream().map(java.io.File::toPath).toList());
    return Guided.group(module, task, tests, setup);
  }

  /** {@code PROPTASTIC_COMMANDS}: the plugin's run, so a rerun line is its. */
  private static String commands(Project project) {
    return ProptasticRun.spelling(project).command("run") + " -Pproptastic.";
  }

  private void say(Fuzz fuzz, String line) {
    if (!fuzz.said().streams()) {
      getLogger().lifecycle(line);
    }
  }

  @TaskAction
  void search() {
    var ready = prepared;
    if (ready == null) {
      throw new GradleException(
          "proptastic: proptasticFuzz wasn't set up as the task graph was ready");
    }
    ready.stopping().clear();
    Run.Answer answer;
    try {
      var searched = ready.why().isEmpty() ? guided(ready) : rounds(ready);
      answer = ready.fuzz().answer(searched, ready.plan(), report(ready), ready.place().where());
    } catch (Failure failure) {
      throw new GradleException(failure.rendered().strip(), failure);
    }
    getLogger().quiet(answer.stdout().stripTrailing());
    if (answer.exit() != 0) {
      throw new GradleException("proptastic: " + ended(answer.exit()) + ", as the summary says");
    }
  }

  /** Why the task fails, by the answer's exit. */
  private static String ended(int exit) {
    return switch (exit) {
      case 1 -> "the search found a counterexample";
      case 3 -> "the search found nothing new, but a property already fails or an input hung";
      default -> "the search was stopped";
    };
  }

  /** The report begun: the project, and when the search was set up. */
  private Report report(Prepared ready) {
    var report = new Report();
    report.setProject(ready.place().dir(), "gradle");
    var began = Instant.ofEpochMilli(ready.began()).truncatedTo(ChronoUnit.MILLIS).toString();
    report.setStarted(began, 0);
    return report;
  }

  /** What a round the build tool stopped found, as the CLI says it when stopped. */
  private String stopped(Prepared ready) {
    try {
      var searched = rounds(ready);
      searched.setStopped(true);
      var where = ready.place().where();
      return ready.fuzz().answer(searched, ready.plan(), report(ready), where).stdout();
    } catch (Failure failure) {
      return failure.rendered();
    }
  }

  private Searched guided(Prepared ready) {
    var plan = ready.plan();
    var fuzz = ready.fuzz();
    var live =
        Live.asked(fuzz.asked().value("progress"), Asked.environment(), line -> say(fuzz, line));
    try {
      var workers = Guided.ready(plan, ready.place().groups());
      return Guided.search(plan, workers, live, line -> say(fuzz, line));
    } catch (Guided.NotReady notReady) {
      throw new GradleException("proptastic: the worker couldn't start: " + notReady.why());
    }
  }

  private Searched rounds(Prepared ready) {
    var round = new Rounds.Round(ready.why().orElse(""), ready.began(), ready.place().ran());
    var searched = Rounds.read(ready.plan(), round, Forced.built(ready.tests()));
    searched.setElapsed(Duration.ofMillis(System.currentTimeMillis() - ready.began()));
    return searched;
  }
}
