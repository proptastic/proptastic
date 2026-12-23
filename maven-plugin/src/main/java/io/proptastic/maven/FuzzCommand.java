package io.proptastic.maven;

import io.proptastic.commands.Failure;
import io.proptastic.commands.Fuzz;
import io.proptastic.commands.Guided;
import io.proptastic.commands.Live;
import io.proptastic.commands.Options;
import io.proptastic.commands.Report;
import io.proptastic.commands.Reports;
import io.proptastic.commands.Rounds;
import io.proptastic.commands.Run;
import io.proptastic.commands.Searched;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.apache.maven.artifact.DependencyResolutionRequiredException;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.resolution.ArtifactRequest;
import org.eclipse.aether.resolution.ArtifactResolutionException;

/**
 * {@code proptastic:fuzz}: a search for a counterexample for as long as {@code -Dproptastic.for}
 * gives, the corpus first, as {@code proptastic fuzz} searches (decisions 56, 70 and 102). Maven's
 * own JDK runs the tests: on 24 or later the build compiles them and the plugin's own fuzz worker
 * searches on their class path with the agent; below it, Surefire runs the properties in a round
 * with a fresh seed, and the search says it isn't coverage-guided, and why.
 */
final class FuzzCommand extends Command {
  private final Fuzz fuzz;
  private final Fuzz.Plan plan;
  private final Optional<String> why;
  private final String ran;
  private final long began = System.currentTimeMillis();
  private final Run.Before before = build.before();

  FuzzCommand(Build build) {
    super(build);
    var options = build.options("fuzz");
    fuzz =
        new Fuzz(
            options,
            Options.args("fuzz", options),
            build.said(options),
            CorpusCommand.environment(build));
    plan = fuzz.plan(List.of(build.module()));
    Reports.asked(options);
    ran = build.spelling().command("fuzz", Build.words(fuzz.args()));
    why = why();
    if (why.isPresent()) {
      fuzz.refuseFixedSeed(plan);
      if (!fuzz.said().streams()) {
        say(Rounds.first(plan, why.get()));
        say(Rounds.searching(plan));
      }
    }
  }

  private static Path java() {
    return Path.of(System.getProperty("java.home"), "bin", "java");
  }

  private Guided.Setup setup() {
    var jars = Guided.Jars.of(build.module().files().resolve("fuzz"));
    return new Guided.Setup(jars, plan.cover(), fuzz.variables(plan, build.commands()));
  }

  /** Why the worker can't search on Maven's JDK, as its first line says it: none when it can. */
  private Optional<String> why() {
    var tests = new Guided.Tests(java(), Optional.of(Runtime.version().feature()), List.of());
    try {
      Guided.group(build.module(), Optional.empty(), tests, setup());
      return Optional.empty();
    } catch (Guided.NotReady notReady) {
      return Optional.of(notReady.why());
    }
  }

  @Override
  Tests tests() {
    return why.isEmpty()
        ? Tests.compiled()
        : Tests.of(plan.chosen(), List.of(), Surefire.failsafe(build.project()));
  }

  @Override
  Map<String, String> variables() {
    return why.isEmpty() ? Map.of() : Rounds.variables(plan, build.commands());
  }

  @Override
  Run.Answer answer() {
    var searched = why.isEmpty() ? guided() : rounds();
    return fuzz.answer(searched, plan, report(), build.where());
  }

  private Report report() {
    var report = new Report();
    report.setProject(build.project().getBasedir().getPath(), "maven");
    report.setStarted(Instant.ofEpochMilli(began).truncatedTo(ChronoUnit.MILLIS).toString(), 0);
    return report;
  }

  /** The worker's search, on the module's test class path. */
  private Searched guided() {
    List<Path> classpath;
    try {
      classpath =
          launched(build.project().getTestClasspathElements().stream().map(Path::of).toList());
    } catch (DependencyResolutionRequiredException e) {
      throw Failure.Code.OTHER.with("the worker couldn't start: " + e.getMessage());
    }
    var tests = new Guided.Tests(java(), Optional.of(Runtime.version().feature()), classpath);
    var live = Live.asked(fuzz.asked().value("progress"), System.getenv(), this::said);
    try {
      var ready = Guided.ready(plan, (module, task) -> Guided.group(module, task, tests, setup()));
      return Guided.search(plan, ready, live, this::said);
    } catch (Guided.NotReady notReady) {
      throw Failure.Code.OTHER.with("the worker couldn't start: " + notReady.why());
    }
  }

  /**
   * {@code classpath}, with a JUnit Platform Launcher of its engine's version where it has none:
   * Surefire brings its own, so a Maven project seldom names one, and the worker needs it.
   */
  private List<Path> launched(List<Path> classpath) {
    var names = classpath.stream().map(path -> String.valueOf(path.getFileName())).toList();
    var engine = "junit-platform-engine-";
    var version =
        names.stream()
            .filter(name -> name.startsWith(engine) && name.endsWith(".jar"))
            .map(name -> name.substring(engine.length(), name.length() - ".jar".length()))
            .findFirst();
    if (version.isEmpty()
        || names.stream().anyMatch(name -> name.startsWith("junit-platform-launcher-"))) {
      return classpath;
    }
    var with = new ArrayList<>(classpath);
    launcher(version.get()).ifPresent(with::add);
    return with;
  }

  /** The JUnit Platform Launcher of {@code version}, fetched as the build fetches its plugins. */
  private Optional<Path> launcher(String version) {
    var launcher =
        new DefaultArtifact("org.junit.platform", "junit-platform-launcher", "jar", version);
    var request =
        new ArtifactRequest(launcher, build.project().getRemoteProjectRepositories(), null);
    try {
      var session = build.session().getRepositorySession();
      return Optional.of(
          build.repositories().resolveArtifact(session, request).getArtifact().getFile().toPath());
    } catch (ArtifactResolutionException e) {
      // the worker says it has no launcher, and why
      return Optional.empty();
    }
  }

  private void said(String line) {
    if (!fuzz.said().streams()) {
      say(line);
    }
  }

  /** What the round Surefire ran found. */
  private Searched rounds() {
    var round = new Rounds.Round(why.orElse(""), began, ran);
    var searched = Rounds.read(plan, round, build.built(before));
    searched.setElapsed(Duration.ofMillis(System.currentTimeMillis() - began));
    return searched;
  }

  @Override
  String left(boolean cancelled) {
    if (!cancelled || why.isEmpty()) {
      return "";
    }
    try {
      var searched = rounds();
      searched.setStopped(true);
      return fuzz.answer(searched, plan, report(), build.where()).stdout();
    } catch (Failure failure) {
      return failure.rendered();
    }
  }
}
