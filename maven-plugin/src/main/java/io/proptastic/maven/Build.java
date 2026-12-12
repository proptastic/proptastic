package io.proptastic.maven;

import io.proptastic.commands.Module;
import io.proptastic.commands.Options;
import io.proptastic.commands.Run;
import io.proptastic.commands.Spelling;
import io.proptastic.commands.Text;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.project.MavenProject;
import org.eclipse.aether.RepositorySystem;

/**
 * One module of the build a goal runs in: where it is, where proptastic's files are, how a person
 * types its commands, and the settings it runs with.
 *
 * @param settings the plugin's settings for the module, by their variables
 * @param repositories Maven's, for what a goal fetches itself
 */
record Build(
    MavenSession session,
    MavenProject project,
    Map<String, String> settings,
    RepositorySystem repositories) {
  /** Where proptastic writes in a module, unless {@code PROPTASTIC_DIR} says. */
  static final String FILES = "target/proptastic";

  /** The directory the build was run in, where the command was typed and the proposals are. */
  Path root() {
    return Path.of(session.getExecutionRootDirectory());
  }

  /**
   * The module, its proptastic directory, and its directory from the root, as {@code -pl} takes it.
   */
  Module module() {
    var dir = project.getBasedir().toPath();
    var shared = Optional.ofNullable(System.getenv("PROPTASTIC_DIR")).map(Path::of);
    var files = shared.filter(Path::isAbsolute).orElseGet(() -> dir.resolve(FILES));
    var path = root().relativize(dir).toString();
    return new Module(dir, files, path);
  }

  /**
   * {@code ./mvnw -pl core proptastic:run}: the wrapper where the build has one, else {@code mvn}.
   */
  Spelling spelling() {
    var program = Files.exists(root().resolve("mvnw")) ? "./mvnw" : "mvn";
    var path = module().path();
    var module = path.isEmpty() ? "" : " -pl " + Text.quoted(path);
    return new Spelling(program + module + " proptastic", Spelling.Style.GOAL, "");
  }

  /** {@code PROPTASTIC_COMMANDS}: the plugin's run, so a rerun line is its (decision 102). */
  String commands() {
    return spelling().command("run") + " -Dproptastic.";
  }

  /** {@code command}'s options, each a {@code -Dproptastic.<name>} user property. */
  Options options(String command) {
    return Options.asked(command, name -> session.getUserProperties().getProperty(name));
  }

  Run.Said said(Options options) {
    return Run.Said.of(options, spelling(), System.getenv());
  }

  Run.Where where() {
    var module = module();
    return new Run.Where(List.of(module), module.files(), root(), version());
  }

  /** Surefire's and Failsafe's report directories, where the build's test reports are. */
  List<Path> reports() {
    var target = Path.of(project.getBuild().getDirectory());
    return List.of(target.resolve("surefire-reports"), target.resolve("failsafe-reports"));
  }

  /** The reports in {@code reports()} before the build ran, to compare the build's reports with. */
  Run.Before before() {
    return Run.Before.of(reports());
  }

  /** What the tests that ran said, from the Surefire's and Failsafe's reports the build wrote. */
  Run.Built built(Run.Before before) {
    return Run.Built.of(reports(), before);
  }

  static String version() {
    var version = Build.class.getPackage().getImplementationVersion();
    return version == null ? "dev" : version;
  }

  /** The options in {@code args}, past the command, each value quoted for a shell. */
  static String[] words(List<String> args) {
    return args.subList(1, args.size()).stream()
        .map(arg ->
            arg.contains("=")
                ? arg.substring(0, arg.indexOf('=') + 1)
                    + Text.quoted(arg.substring(arg.indexOf('=') + 1))
                : arg)
        .toArray(String[]::new);
  }
}
