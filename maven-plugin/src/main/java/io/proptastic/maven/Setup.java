package io.proptastic.maven;

import io.proptastic.commands.Failure;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Singleton;
import org.apache.maven.AbstractMavenLifecycleParticipant;
import org.apache.maven.MavenExecutionException;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.project.MavenProject;
import org.eclipse.aether.RepositorySystem;
import org.jspecify.annotations.Nullable;

/**
 * The plugin as a lifecycle extension ({@code <extensions>true</extensions>}), as mutastic's is:
 * once the projects are read, each module's settings go on Surefire and Failsafe; and when the
 * build was asked for one of proptastic's goals, the goal is set up as the CLI's command would be,
 * its tests chosen and the phase that runs them put in before it. When the build ends, or is
 * stopped, before a goal answered, what it left to say is said (decision 102).
 */
@Named("proptastic")
@Singleton
public class Setup extends AbstractMavenLifecycleParticipant {
  static final String KEY = "io.proptastic:proptastic-maven-plugin";

  private final List<Command> commands = new ArrayList<>();
  private final RepositorySystem repositories;
  private @Nullable Thread stopping;

  /** The extension, with Maven's repositories, for what a goal fetches itself. */
  @Inject
  public Setup(RepositorySystem repositories) {
    this.repositories = repositories;
  }

  @Override
  public void afterProjectsRead(MavenSession session) throws MavenExecutionException {
    var goal = Goals.command(session.getGoals());
    var phase = "";
    for (var project : session.getProjects()) {
      var plugin = project.getPlugin(KEY);
      if (plugin == null) {
        continue;
      }
      var settings = Settings.of(plugin, session.getUserProperties());
      var variables = new LinkedHashMap<String, String>(settings);
      variables.putAll(Models.configure(project, plugin, settings));
      Tests tests = null;
      if (goal.isPresent() && !project.getPackaging().equals("pom")) {
        var command = prepared(goal.get(), new Build(session, project, settings, repositories));
        variables.putAll(command.variables());
        tests = command.tests();
        phase = Goals.later(phase, tests.phase());
      }
      Surefire.configure(project, variables, tests);
    }
    Goals.insert(session.getGoals(), phase);
  }

  /** {@code goal}'s command for the module, set up, kept where its goal finds it. */
  private Command prepared(String goal, Build build) throws MavenExecutionException {
    MavenProject project = build.project();
    try {
      var command = Command.of(goal, build);
      project.setContextValue(Command.KEY, command.handed());
      watch(command);
      return command;
    } catch (Failure failure) {
      throw new MavenExecutionException(failure.rendered().strip(), project.getFile());
    }
  }

  /** Says what {@code command} left to say if the build is stopped, as Ctrl-C stops Maven. */
  private synchronized void watch(Command command) {
    commands.add(command);
    if (stopping == null) {
      var hook = new Thread(() -> said(true), "proptastic: stopped");
      Runtime.getRuntime().addShutdownHook(hook);
      stopping = hook;
    }
  }

  private synchronized void said(boolean cancelled) {
    for (var command : commands) {
      var left = command.unanswered(cancelled);
      if (!left.isEmpty()) {
        Command.say(left);
      }
    }
  }

  @Override
  public void afterSessionEnd(MavenSession session) {
    said(false);
    synchronized (this) {
      var hook = stopping;
      if (hook != null) {
        try {
          Runtime.getRuntime().removeShutdownHook(hook);
        } catch (IllegalStateException stopping) {
          // the JVM is stopping, as Ctrl-C stops Maven: the hook has said it already
        }
      }
      stopping = null;
      commands.clear();
    }
  }
}
