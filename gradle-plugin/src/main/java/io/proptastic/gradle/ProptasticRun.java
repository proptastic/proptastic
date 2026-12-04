package io.proptastic.gradle;

import io.proptastic.commands.Failure;
import io.proptastic.commands.Module;
import io.proptastic.commands.Options;
import io.proptastic.commands.Report;
import io.proptastic.commands.Run;
import io.proptastic.commands.Spelling;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.testing.Test;
import org.gradle.work.DisableCachingByDefault;
import org.jspecify.annotations.Nullable;

/**
 * {@code proptasticRun}: the project's properties through its own test tasks, forced to run with
 * the settings asked for, failures kept from stopping the build, then {@code run}'s answer from the
 * events they wrote, as the CLI gives it (decisions 50 and 102).
 */
@DisableCachingByDefault(because = "it runs the tests again and reads what they left")
public abstract class ProptasticRun extends DefaultTask {
  private transient @Nullable Prepared prepared;

  /** What the run was set up with, as the task graph was ready. */
  private record Prepared(Run run, Run.Plan plan, List<Test> tests, Report report, long began) {}

  static void register(Project project) {
    var run =
        project
            .getTasks()
            .register(
                "proptasticRun",
                ProptasticRun.class,
                task -> {
                  task.setGroup("proptastic");
                  task.setDescription(
                      "Runs the properties with the build's own test tasks and summarises them.");
                  task.dependsOn(project.getTasks().withType(Test.class));
                  task.notCompatibleWithConfigurationCache("it sets up the test tasks it runs");
                });
    project
        .getGradle()
        .getTaskGraph()
        .whenReady(
            graph -> {
              if (graph.hasTask(run.get())) {
                run.get().prepare(project);
              }
            });
  }

  /** The commands a person types for this project, each the build's own. */
  static Spelling spelling(Project project) {
    var root = project.getRootDir().toPath();
    var gradle = Files.exists(root.resolve("gradlew")) ? "./gradlew" : "gradle";
    var path = project.getPath().equals(":") ? "" : project.getPath() + ":";
    return new Spelling(gradle + " " + path + "proptastic", Spelling.Style.TASK, "");
  }

  static Module module(Project project) {
    var dir = project.getProjectDir().toPath();
    var shared = Optional.ofNullable(Asked.environment().get("PROPTASTIC_DIR")).map(Path::of);
    var files =
        shared
            .filter(Path::isAbsolute)
            .orElseGet(
                () ->
                    project
                        .getLayout()
                        .getBuildDirectory()
                        .dir("proptastic")
                        .get()
                        .getAsFile()
                        .toPath());
    return new Module(dir, files);
  }

  private void prepare(Project project) {
    var options = Asked.of("run", project.getProviders());
    var spelling = spelling(project);
    var said = Said.of(options, spelling);
    var run = new Run(options, Asked.args("run", options), said);
    var report = new Report();
    report.setRan(spelling.command("run", words(Asked.args("run", options))));
    report.setProject(project.getProjectDir().getPath(), "gradle");
    try {
      var plan = run.plan(List.of(module(project)));
      var variables = run.variables(spelling.command("run") + " -Pproptastic.");
      var tests = Forced.tests(project, plan, variables);
      prepared = new Prepared(run, plan, tests, report, System.currentTimeMillis());
    } catch (Failure failure) {
      throw new GradleException(failure.rendered().strip(), failure);
    }
  }

  private static String[] words(List<String> args) {
    return args.subList(1, args.size()).stream()
        .map(
            arg ->
                arg.contains("=")
                    ? arg.substring(0, arg.indexOf('=') + 1)
                        + io.proptastic.commands.Text.quoted(arg.substring(arg.indexOf('=') + 1))
                    : arg)
        .toArray(String[]::new);
  }

  @TaskAction
  void summarise() {
    var ready = prepared;
    if (ready == null) {
      throw new GradleException(
          "proptastic: proptasticRun wasn't set up as the task graph was ready");
    }
    var report = ready.report();
    var began = Instant.ofEpochMilli(ready.began()).truncatedTo(ChronoUnit.MILLIS).toString();
    report.setStarted(began, System.currentTimeMillis() - ready.began());
    Run.Answer answer;
    try {
      answer = ready.run().after(ready.plan(), report, built(ready.tests()), where(getProject()));
    } catch (Failure failure) {
      throw new GradleException(failure.rendered().strip(), failure);
    }
    getLogger().quiet(answer.stdout().stripTrailing());
    if (answer.exit() != 0) {
      throw new GradleException(
          answer.stderr().isEmpty()
              ? "proptastic: a property has a counterexample, as the summary says"
              : answer.stderr().strip());
    }
  }

  private static Run.Where where(Project project) {
    var module = module(project);
    var cwd = project.getGradle().getStartParameter().getCurrentDir().toPath();
    return new Run.Where(List.of(module), module.files(), cwd, version());
  }

  /** Whether the tests that ran all passed, from their JUnit XML, and the ones that didn't. */
  private static Run.Built built(List<Test> tests) {
    var failing = new ArrayList<String>();
    for (var test : tests) {
      var dir = test.getReports().getJunitXml().getOutputLocation().get().getAsFile().toPath();
      if (!Files.isDirectory(dir)) {
        continue;
      }
      try (Stream<Path> files = Files.list(dir)) {
        for (var file : files.filter(path -> path.toString().endsWith(".xml")).sorted().toList()) {
          var text = Files.readString(file, StandardCharsets.UTF_8);
          if (text.contains("<failure") || text.contains("<error")) {
            failing.add(file.getFileName().toString());
          }
        }
      } catch (IOException e) {
        failing.add(dir.toString());
      }
    }
    return new Run.Built(
        failing.isEmpty(), "Its tests failed", failing.stream().limit(10).toList());
  }

  private static String version() {
    var version = ProptasticRun.class.getPackage().getImplementationVersion();
    return version == null ? "dev" : version;
  }

  /**
   * How the answer is written: {@code -Pproptastic.format}, else the environment's, else concise.
   */
  static final class Said {
    private Said() {}

    static Run.Said of(Options options, Spelling spelling) {
      var environment = Asked.environment();
      var format =
          options
              .value("format")
              .or(() -> Optional.ofNullable(environment.get("PROPTASTIC_FORMAT")))
              .orElse(agent(environment) ? "agent" : "concise");
      var color =
          options.value("color").or(() -> Optional.ofNullable(environment.get("PROPTASTIC_COLOR")));
      boolean colored =
          color.map("always"::equals).orElse(false)
              || (color.isEmpty() && !blank(environment.get("FORCE_COLOR")));
      return new Run.Said(format, colored, spelling);
    }

    private static boolean agent(java.util.Map<String, String> environment) {
      return List.of("1", "true", "on").contains(environment.getOrDefault("PROPTASTIC_AGENT", ""));
    }

    private static boolean blank(@Nullable String value) {
      return value == null || value.isEmpty();
    }
  }
}
