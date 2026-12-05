package io.proptastic.maven;

import io.proptastic.commands.Lake;
import io.proptastic.commands.Tlc;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Map;
import org.apache.maven.model.Plugin;
import org.apache.maven.model.PluginExecution;
import org.apache.maven.project.MavenProject;

/**
 * The model goals, put in a module's build by the extension where its models are (decision 103):
 * {@code lake-build} before the tests when {@code models/lean} is a Lake project; and when a spec
 * in {@code models/tla} has a config of its own name, {@code tlc-check} at {@code verify}, and
 * {@code tlc-fetch} before the tests, with {@code PROPTASTIC_TLC} on them, unless the build or the
 * environment gives it.
 */
final class Models {
  private Models() {}

  /** Where the plugin keeps the TLC it fetches, in {@code target}. */
  static Path fetched(Path target) {
    return target.resolve("proptastic/tools").resolve(Tlc.jarName());
  }

  /**
   * Puts the model goals in {@code project}'s build, and returns the variables its tests need:
   * {@code PROPTASTIC_TLC} when the plugin fetches it.
   */
  static Map<String, String> configure(
      MavenProject project, Plugin plugin, Map<String, String> settings) {
    var models =
        project.getBasedir().toPath().resolve(settings.getOrDefault("PROPTASTIC_MODELS", "models"));
    if (Lake.project(models.resolve("lean"))) {
      plugin.addExecution(execution("lake-build", "process-test-classes"));
    }
    if (!followed(models.resolve("tla"))) {
      return Map.of();
    }
    plugin.addExecution(execution("tlc-check", "verify"));
    if (settings.containsKey("PROPTASTIC_TLC") || System.getenv("PROPTASTIC_TLC") != null) {
      return Map.of();
    }
    plugin.addExecution(execution("tlc-fetch", "process-test-classes"));
    var target = Path.of(project.getBuild().getDirectory());
    return Map.of("PROPTASTIC_TLC", fetched(target).toString());
  }

  private static PluginExecution execution(String goal, String phase) {
    var execution = new PluginExecution();
    execution.setId("proptastic-" + goal);
    execution.setPhase(phase);
    execution.addGoal(goal);
    return execution;
  }

  private static boolean followed(Path tla) {
    try {
      return !Tlc.specs(tla).isEmpty();
    } catch (IOException unreadable) {
      throw new UncheckedIOException(unreadable);
    }
  }
}
