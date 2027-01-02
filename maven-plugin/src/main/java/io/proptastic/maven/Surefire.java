package io.proptastic.maven;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.apache.maven.model.ConfigurationContainer;
import org.apache.maven.project.MavenProject;
import org.codehaus.plexus.util.xml.Xpp3Dom;
import org.jspecify.annotations.Nullable;

/**
 * Surefire's and Failsafe's configuration, as the plugin sets it before the build: the settings and
 * a goal's variables as {@code environmentVariables}, so the tests' JVM has them (decision 49);
 * and, for a goal, which tests run and that a failing one doesn't stop the build, which the goal's
 * answer says instead. Set on the plugin and on each of its executions, where the pom's own
 * configuration was merged when the project was read; the pom's own entries are kept beneath.
 */
final class Surefire {
  private Surefire() {}

  static final String SUREFIRE = "maven-surefire-plugin";
  static final String FAILSAFE = "maven-failsafe-plugin";

  /** Whether the module's build runs Failsafe's integration tests. */
  static boolean failsafe(MavenProject project) {
    return project.getBuildPlugins().stream()
        .anyMatch(plugin -> plugin.getArtifactId().equals(FAILSAFE));
  }

  /** The names of the classes Surefire runs, and Failsafe, where no configuration says others. */
  private static final Pattern NAMED =
      Pattern.compile("(?:Test.*|.*Test|.*Tests|.*TestCase|IT.*|.*IT|.*ITCase)");

  /** The names of the classes the module's build runs; none when its pom says which it does. */
  static Optional<Pattern> names(MavenProject project) {
    boolean told =
        project.getBuildPlugins().stream()
            .filter(plugin -> Set.of(SUREFIRE, FAILSAFE).contains(plugin.getArtifactId()))
            .flatMap(plugin -> Stream.concat(Stream.of(plugin), plugin.getExecutions().stream()))
            .map(container -> (Xpp3Dom) container.getConfiguration())
            .anyMatch(said -> said != null && said.getChild("includes") != null);
    return told ? Optional.empty() : Optional.of(NAMED);
  }

  /** Sets {@code variables} on the module's tests, and, with {@code tests}, which run. */
  static void configure(
      MavenProject project, Map<String, String> variables, @Nullable Tests tests) {
    boolean failsafe = failsafe(project);
    for (var plugin : project.getBuildPlugins()) {
      var artifact = plugin.getArtifactId();
      if (!artifact.equals(SUREFIRE) && !artifact.equals(FAILSAFE)) {
        continue;
      }
      var ours = configuration(variables, tests, artifact.equals(FAILSAFE), failsafe);
      merge(plugin, ours);
      plugin.getExecutions().forEach(execution -> merge(execution, ours));
    }
  }

  private static void merge(ConfigurationContainer container, Xpp3Dom ours) {
    var theirs = (Xpp3Dom) container.getConfiguration();
    container.setConfiguration(Xpp3Dom.mergeXpp3Dom(new Xpp3Dom(ours), theirs));
  }

  /** The configuration a plugin, Failsafe or Surefire, gets. */
  private static Xpp3Dom configuration(
      Map<String, String> variables, @Nullable Tests tests, boolean integration, boolean failsafe) {
    var configuration = new Xpp3Dom("configuration");
    var environment = new Xpp3Dom("environmentVariables");
    variables.forEach((name, value) -> environment.addChild(child(name, value)));
    configuration.addChild(environment);
    if (tests == null) {
      return configuration;
    }
    if (!tests.run()) {
      configuration.addChild(child("skipTests", "true"));
      return configuration;
    }
    configuration.addChild(child("testFailureIgnore", "true"));
    if (tests.filtered()) {
      var test = integration ? tests.integration(failsafe) : tests.unit(failsafe);
      configuration.addChild(child("test", test.isEmpty() ? "!*" : test));
      configuration.addChild(child("failIfNoSpecifiedTests", "false"));
    }
    return configuration;
  }

  private static Xpp3Dom child(String name, String value) {
    var child = new Xpp3Dom(name);
    child.setValue(value);
    return child;
  }
}
