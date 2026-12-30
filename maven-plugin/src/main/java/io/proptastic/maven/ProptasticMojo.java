package io.proptastic.maven;

import io.proptastic.commands.Run;
import java.util.List;
import java.util.function.Supplier;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;
import org.jspecify.annotations.Nullable;

/**
 * What every goal shares: the answer of the command the extension set up for the module before the
 * build, printed as the CLI prints it, the build failing on the CLI's failing exits. The settings
 * are entries of the plugin's {@code <configuration>}, each named as the Gradle extension names it;
 * the extension reads them and sets them on Surefire and Failsafe, so a goal takes them only so
 * Maven knows them.
 */
abstract class ProptasticMojo extends AbstractMojo {
  @Parameter(defaultValue = "${project}", readonly = true, required = true)
  @Nullable MavenProject project;

  @Parameter @Nullable String seed;

  @Parameter @Nullable String tries;

  @Parameter @Nullable String shrink;

  @Parameter @Nullable String redraws;

  @Parameter @Nullable String profile;

  @Parameter @Nullable String budget;

  @Parameter @Nullable String certainty;

  @Parameter @Nullable String incomplete;

  @Parameter @Nullable String replay;

  @Parameter @Nullable String dir;

  @Parameter @Nullable String corpus;

  @Parameter @Nullable String corpusRecord;

  @Parameter @Nullable String corpusRekey;

  @Parameter @Nullable String fuzzKeep;

  @Parameter @Nullable String models;

  @Parameter @Nullable String tlc;

  @Parameter @Nullable String modelUnavailableSkip;

  @Parameter @Nullable String statistics;

  @Parameter @Nullable String tokens;

  @Parameter @Nullable String color;

  @Parameter @Nullable String explain;

  @Parameter @Nullable String agent;

  @Parameter @Nullable String commands;

  @Parameter @Nullable String events;

  @Parameter @Nullable String log;

  @Parameter @Nullable String mutant;

  @Parameter @Nullable String corpusMatrix;

  @Override
  public void execute() throws MojoExecutionException, MojoFailureException {
    var module = project;
    if (module == null || module.getPackaging().equals("pom")) {
      return;
    }
    if (!(module.getContextValue(Command.KEY) instanceof Supplier<?> command)) {
      throw new MojoExecutionException(
          "proptastic: the plugin sets up its goals as a build extension: give it"
              + " <extensions>true</extensions> in the pom's <plugin>");
    }
    var said = (List<?>) command.get();
    var answer = new Run.Answer((String) said.get(0), (String) said.get(1), (Integer) said.get(2));
    Command.say(answer.stdout());
    if (answer.exit() != 0) {
      throw new MojoFailureException(
          answer.stderr().isEmpty()
              ? "proptastic: " + failed(answer.exit())
              : answer.stderr().strip());
    }
  }

  /** Why the build fails, as the answer said it: its exit. */
  private static String failed(int exit) {
    return switch (exit) {
      case 3 ->
          "nothing new was found, but a property already fails or an input hung, as the"
              + " answer says";
      case 130 -> "it was stopped, as the summary says";
      default -> "a property has a counterexample, as the answer says";
    };
  }
}
