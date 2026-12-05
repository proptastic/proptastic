package io.proptastic.gradle;

import io.proptastic.commands.Corpus;
import io.proptastic.commands.Failure;
import io.proptastic.commands.Module;
import io.proptastic.commands.Run;
import io.proptastic.commands.Text;
import java.util.HashMap;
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
 * {@code proptasticCorpus}: the inputs kept, {@code .proptastic/corpus/}, as {@code proptastic
 * corpus} shows, merges and prunes them (decisions 58 and 102). A prune whose properties have stale
 * entries runs them first, through their test task, with {@code PROPTASTIC_CORPUS_REKEY=true} and
 * no tries, so the library re-keys those that still decode; otherwise no test runs. It reads the
 * corpus settings, {@code corpus} and {@code corpusMatrix}, from the extension as the tests would,
 * a {@code PROPTASTIC_*} variable of the build's environment beneath it.
 */
@DisableCachingByDefault(because = "it reads and prunes the corpus, which the tests write")
public abstract class ProptasticCorpus extends DefaultTask {
  private transient @Nullable Prepared prepared;

  /** What the answer was set up with, as the task graph was ready. */
  private record Prepared(Corpus corpus, Corpus.Plan plan, java.nio.file.Path project) {}

  static void register(Project project) {
    var corpus =
        project
            .getTasks()
            .register(
                "proptasticCorpus",
                ProptasticCorpus.class,
                task -> {
                  task.setGroup("proptastic");
                  task.setDescription("Shows, merges or prunes the inputs kept in the corpus.");
                  task.dependsOn(project.getTasks().withType(Test.class));
                  task.getOutputs().upToDateWhen(each -> false);
                  task.notCompatibleWithConfigurationCache("it sets up the test tasks it runs");
                });
    project
        .getGradle()
        .getTaskGraph()
        .whenReady(
            graph -> {
              if (graph.hasTask(corpus.get())) {
                corpus.get().prepare(project);
              }
            });
  }

  private void prepare(Project project) {
    var options = Asked.of("corpus", project.getProviders());
    var spelling = ProptasticRun.spelling(project);
    var where = ProptasticRun.where(project);
    var corpus =
        new Corpus(
            options,
            Asked.args("corpus", options),
            ProptasticRun.Said.of(options, spelling),
            environment(project),
            where.cwd());
    try {
      var plan = corpus.plan(where.modules());
      var stale = options.flag("prune") ? plan.stale() : List.<Module.Known>of();
      if (stale.isEmpty()) {
        Forced.none(project, "proptasticCorpus reads the corpus");
      } else {
        rekeying(project, stale);
      }
      prepared = new Prepared(corpus, plan, project.getRootDir().toPath());
    } catch (Failure failure) {
      throw new GradleException(failure.rendered().strip(), failure);
    }
  }

  /**
   * The test tasks that run {@code stale}, the properties with stale entries, set up to run them
   * with no tries and {@code PROPTASTIC_CORPUS_REKEY=true}, so the library re-keys those that still
   * decode.
   */
  private void rekeying(Project project, List<Module.Known> stale) {
    var spelling = ProptasticRun.spelling(project);
    var variables =
        Map.of(
            "PROPTASTIC_COMMANDS", spelling.command("run") + " -Pproptastic.",
            "PROPTASTIC_TRIES", "0",
            "PROPTASTIC_CORPUS_REKEY", "true");
    Forced.tests(project, new Run.Plan(stale, stale), variables);
    var only = stale.stream().map(each -> "--only=" + Text.quoted(each.property().id()));
    var ran = spelling.command("run", only.toArray(String[]::new));
    getLogger().lifecycle(Corpus.rekeying(ran).strip());
  }

  /**
   * The variables the tests would have: the build's own {@code PROPTASTIC_*}, then the settings the
   * extension and the {@code -Pproptastic.<name>} properties give.
   */
  private static Map<String, String> environment(Project project) {
    var environment = new HashMap<String, String>();
    Asked.environment()
        .forEach(
            (name, value) -> {
              if (name.startsWith("PROPTASTIC_")) {
                environment.put(name, value);
              }
            });
    var extension = project.getExtensions().getByType(ProptasticExtension.class);
    environment.putAll(ProptasticPlugin.settings(project, extension).get());
    return environment;
  }

  @TaskAction
  void answer() {
    var ready = prepared;
    if (ready == null) {
      throw new GradleException(
          "proptastic: proptasticCorpus wasn't set up as the task graph was ready");
    }
    try {
      var answer = ready.corpus().answer(ready.plan(), ready.project());
      getLogger().quiet(answer.stdout().stripTrailing());
    } catch (Failure failure) {
      throw new GradleException(failure.rendered().strip(), failure);
    }
  }
}
