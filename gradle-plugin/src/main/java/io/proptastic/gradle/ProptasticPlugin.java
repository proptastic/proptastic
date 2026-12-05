package io.proptastic.gradle;

import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.inject.Inject;
import org.gradle.api.Action;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.Task;
import org.gradle.api.flow.FlowProviders;
import org.gradle.api.flow.FlowScope;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.testing.Test;

/**
 * {@code io.proptastic}: the {@code proptastic { }} extension, each setting set as its variable on
 * every test task, a {@code -Pproptastic.<name>} beating the build file, and the commands as tasks,
 * {@code proptasticRun} first (decision 102).
 */
public final class ProptasticPlugin implements Plugin<Project> {
  private final FlowScope flows;
  private final FlowProviders outcome;

  /**
   * The plugin, with where it says what a cancelled build stopped, and what the build's work came
   * to.
   */
  @Inject
  public ProptasticPlugin(FlowScope flows, FlowProviders outcome) {
    this.flows = flows;
    this.outcome = outcome;
  }

  /** Where a test task keeps the variables {@code proptasticRun} asked for, for its run. */
  static final String RUN = "proptastic.run";

  @Override
  public void apply(Project project) {
    var extension = project.getExtensions().create("proptastic", ProptasticExtension.class);
    var settings = settings(project, extension);
    var outside = project.getProviders().environmentVariablesPrefixedBy("PROPTASTIC_");
    // the entries a run replays; property.txt, which a run writes beside them, says only which
    // property a folder is, so it's left out, or each run would make the next one's tests stale
    var corpus =
        project
            .fileTree(project.file(".proptastic/corpus"))
            .matching(entries -> entries.include("*/*.txt").exclude("*/property.txt"));
    project
        .getTasks()
        .withType(Test.class)
        .configureEach(
            test -> {
              test.getInputs().property("proptastic.settings", settings);
              test.getInputs().property("proptastic.environment", outside);
              test.getInputs()
                  .files(corpus)
                  .withPropertyName("proptastic.corpus")
                  .withPathSensitivity(PathSensitivity.RELATIVE)
                  .ignoreEmptyDirectories()
                  .optional();
              test.doFirst("proptastic's settings", new Environment(settings));
            });
    project.getPlugins().withType(JavaPlugin.class, java -> tasks(project, settings, outside));
  }

  /** The commands as tasks, and the models', once the project has tests. */
  private void tasks(
      Project project,
      Provider<Map<String, String>> settings,
      Provider<Map<String, String>> outside) {
    Models.register(project, settings, outside);
    Stopping.of(project, flows, outcome);
    ProptasticRun.register(project);
    ProptasticFuzz.register(project);
    ProptasticExplain.register(project);
    ProptasticExample.register(project);
    ProptasticCorpus.register(project);
  }

  /**
   * Each setting the build file or a {@code -Pproptastic.<name>} gives, by its variable, the
   * property first.
   */
  static Provider<Map<String, String>> settings(Project project, ProptasticExtension extension) {
    var providers = project.getProviders();
    var given = new LinkedHashMap<String, Provider<String>>();
    extension
        .entries()
        .forEach(
            (name, entry) ->
                given.put(
                    variable(name), providers.gradleProperty("proptastic." + name).orElse(entry)));
    return project.provider(
        () -> {
          var set = new LinkedHashMap<String, String>();
          given.forEach(
              (variable, value) -> {
                if (value.isPresent() && !value.get().isEmpty()) {
                  set.put(variable, value.get());
                }
              });
          return set;
        });
  }

  /** {@code corpusRecord}'s variable, {@code PROPTASTIC_CORPUS_RECORD}. */
  static String variable(String name) {
    return "PROPTASTIC_"
        + name.replaceAll("(?<upper>[A-Z])", "_${upper}").toUpperCase(java.util.Locale.ROOT);
  }

  /** Sets the settings on the test task as it starts, then what {@code proptasticRun} asked for. */
  private record Environment(Provider<Map<String, String>> settings)
      implements Action<Task>, Serializable {
    private static final long serialVersionUID = 1L;

    @Override
    public void execute(Task task) {
      var test = (Test) task;
      test.environment(settings.get());
      var extra = test.getExtensions().getExtraProperties();
      if (extra.has(RUN) && extra.get(RUN) instanceof Map<?, ?> run) {
        run.forEach((name, value) -> test.environment(String.valueOf(name), String.valueOf(value)));
      }
    }
  }
}
