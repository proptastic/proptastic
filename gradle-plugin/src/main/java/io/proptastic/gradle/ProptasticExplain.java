package io.proptastic.gradle;

import io.proptastic.commands.Explain;
import io.proptastic.commands.Failure;
import io.proptastic.commands.Run;
import io.proptastic.commands.Spelling;
import io.proptastic.commands.Text;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.testing.Test;
import org.gradle.work.DisableCachingByDefault;
import org.jspecify.annotations.Nullable;

/**
 * {@code proptasticExplain}: what proptastic knows of a property from its last run, {@code
 * -Pproptastic.property} and {@code -Pproptastic.outcome} naming it, as {@code proptastic explain}
 * says it (decisions 57 and 102). A property with no last run runs once first, through the test
 * task that runs it; otherwise no test runs.
 */
@DisableCachingByDefault(because = "it reads what the last run left")
public abstract class ProptasticExplain extends DefaultTask {
  private transient @Nullable Prepared prepared;

  /** What the answer was set up with, as the task graph was ready. */
  private record Prepared(Explain explain, Explain.Plan plan, Path project) {}

  static void register(Project project) {
    var explain =
        project
            .getTasks()
            .register(
                "proptasticExplain",
                ProptasticExplain.class,
                task -> {
                  task.setGroup("proptastic");
                  task.setDescription(
                      "Says what proptastic knows of a property from its last run.");
                  task.dependsOn(project.getTasks().withType(Test.class));
                  task.getOutputs().upToDateWhen(each -> false);
                  task.notCompatibleWithConfigurationCache("it sets up the test tasks it runs");
                });
    project
        .getGradle()
        .getTaskGraph()
        .whenReady(
            graph -> {
              if (graph.hasTask(explain.get())) {
                explain.get().prepare(project);
              }
            });
  }

  private void prepare(Project project) {
    var spelling = ProptasticRun.spelling(project);
    var explain = explain(project, spelling);
    try {
      var plan = explain.plan(List.of(ProptasticRun.module(project)));
      var unrun = plan.unrun();
      if (unrun.isEmpty()) {
        Forced.none(project, "proptasticExplain reads the last run");
      } else {
        var commands = spelling.command("run") + " -Pproptastic.";
        Forced.tests(
            project, new Run.Plan(plan.known(), unrun), Map.of("PROPTASTIC_COMMANDS", commands));
        for (var each : unrun) {
          var id = "--only=" + Text.quoted(each.property().id());
          getLogger().lifecycle(Explain.runsOnce(each, spelling.command("run", id)).strip());
        }
      }
      prepared = new Prepared(explain, plan, project.getRootDir().toPath());
    } catch (Failure failure) {
      throw new GradleException(failure.rendered().strip(), failure);
    }
  }

  /** The command as this build asks it, reading the corpus where the tests' environment puts it. */
  private static Explain explain(Project project, Spelling spelling) {
    var options = Asked.of("explain", project.getProviders());
    return new Explain(
        options,
        Asked.args("explain", options),
        ProptasticRun.Said.of(options, spelling),
        ProptasticCorpus.environment(project));
  }

  @TaskAction
  void explain() {
    var ready = prepared;
    if (ready == null) {
      throw new GradleException(
          "proptastic: proptasticExplain wasn't set up as the task graph was ready");
    }
    try {
      var answer = ready.explain().answer(ready.plan(), ready.project());
      getLogger().quiet(answer.stdout().stripTrailing());
    } catch (Failure failure) {
      throw new GradleException(failure.rendered().strip(), failure);
    }
  }
}
