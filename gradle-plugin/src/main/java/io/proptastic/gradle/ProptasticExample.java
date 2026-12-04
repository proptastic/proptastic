package io.proptastic.gradle;

import io.proptastic.commands.Example;
import io.proptastic.commands.Failure;
import io.proptastic.commands.Run;
import io.proptastic.commands.Text;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.compile.JavaCompile;
import org.gradle.api.tasks.testing.Test;
import org.gradle.work.DisableCachingByDefault;
import org.jspecify.annotations.Nullable;

/**
 * {@code proptasticExample}: a counterexample kept as an {@code .example(…)} in the property's
 * code, as {@code proptastic example} keeps it (decisions 51, 54, 55 and 102). Bare, it lists
 * what's waiting; {@code -Pproptastic.id} pins one, {@code -Pproptastic.accept} a proposal, before
 * the build compiles the tests, then the test task that runs the property replays its examples
 * alone, and the task says how the example did. A build that fails before that, as a pinned line
 * that doesn't compile fails it, takes the line out again and says so after the build's own
 * failure. {@code -Pproptastic.propose}, {@code -Pproptastic.remove} and {@code -Pproptastic.prune}
 * run no test.
 */
@DisableCachingByDefault(because = "it edits the tests' source and reads what they left")
public abstract class ProptasticExample extends DefaultTask {
  private transient @Nullable Prepared prepared;

  /** What the answer was set up with: the plan, and the pin made and how it's checked, if any. */
  private record Prepared(
      Example example,
      Example.Plan plan,
      Optional<Example.Pinned> pinned,
      List<Test> tests,
      String ran,
      long start,
      Stopping stopping) {}

  static void register(Project project) {
    var example =
        project
            .getTasks()
            .register(
                "proptasticExample",
                ProptasticExample.class,
                task -> {
                  task.setGroup("proptastic");
                  task.setDescription(
                      "Lists the counterexamples waiting, or pins, proposes or removes one.");
                  task.dependsOn(project.getTasks().withType(Test.class));
                  task.getOutputs().upToDateWhen(each -> false);
                  task.notCompatibleWithConfigurationCache("it sets up the test tasks it runs");
                });
    project
        .getGradle()
        .getTaskGraph()
        .whenReady(
            graph -> {
              if (graph.hasTask(example.get())) {
                example.get().prepare(project);
              }
            });
  }

  private void prepare(Project project) {
    var options = Asked.of("example", project.getProviders());
    var spelling = ProptasticRun.spelling(project);
    boolean ci = Asked.environment().containsKey("CI");
    var example = new Example(options, ProptasticRun.Said.of(options, spelling), ci);
    var where = ProptasticRun.where(project);
    try {
      var plan = example.plan(where.modules(), project.getRootDir().toPath(), where.cwd());
      if (plan.pending().isEmpty()) {
        Forced.none(project, "proptasticExample reads what's waiting");
        var stopping = Stopping.of(project);
        prepared = new Prepared(example, plan, Optional.empty(), List.of(), "", 0, stopping);
      } else {
        prepared = checking(project, example, plan);
      }
    } catch (Failure failure) {
      throw new GradleException(failure.rendered().strip(), failure);
    }
  }

  /**
   * The pin made, and the test task that runs its property alone, replaying only, set up to check
   * it; a build that fails before the answer takes it out again.
   */
  private static Prepared checking(Project project, Example example, Example.Plan plan) {
    var spelling = ProptasticRun.spelling(project);
    var pending = plan.pending().orElseThrow();
    var known = pending.known();
    var ran = spelling.command("run", "--only=" + Text.quoted(known.property().id()), "--replay");
    var variables =
        Map.of(
            "PROPTASTIC_COMMANDS",
            spelling.command("run") + " -Pproptastic.",
            "PROPTASTIC_TRIES",
            "0");
    var tests = Forced.tests(project, new Run.Plan(List.of(known), List.of(known)), variables);
    var pinned = example.pin(plan, pending);
    recompiled(project, pinned.file());
    long start = System.currentTimeMillis();
    var stopping = Stopping.of(project);
    var check = new Example.Check(ran, start, false, List.of());
    stopping.onFailure(() -> example.undone(pinned, check).rendered());
    return new Prepared(example, plan, Optional.of(pinned), tests, ran, start, stopping);
  }

  /**
   * The compile tasks of {@code file} run, and compile it whole: the pin was written as the build
   * began, and Gradle's file-system watching may not have seen it by the time they're checked.
   */
  private static void recompiled(Project project, java.nio.file.Path file) {
    for (var compile : project.getTasks().withType(JavaCompile.class)) {
      if (compile.getSource().getFiles().contains(file.toFile())) {
        compile.getOptions().setIncremental(false);
        compile.getOutputs().upToDateWhen(task -> false);
      }
    }
  }

  @TaskAction
  void answer() {
    var ready = prepared;
    if (ready == null) {
      throw new GradleException(
          "proptastic: proptasticExample wasn't set up as the task graph was ready");
    }
    ready.stopping().clear();
    try {
      Run.Answer answer;
      if (ready.pinned().isPresent()) {
        var built = Forced.built(ready.tests());
        var check = new Example.Check(ready.ran(), ready.start(), built.passed(), built.tail());
        answer = ready.example().checked(ready.plan(), ready.pinned().get(), check);
      } else {
        answer = ready.example().answer(ready.plan());
      }
      getLogger().quiet(answer.stdout().stripTrailing());
    } catch (Failure failure) {
      throw new GradleException(failure.rendered().strip(), failure);
    }
  }
}
