package io.proptastic.gradle;

import io.proptastic.commands.Lake;
import io.proptastic.commands.Tlc;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.gradle.api.Action;
import org.gradle.api.Project;
import org.gradle.api.Task;
import org.gradle.api.file.Directory;
import org.gradle.api.file.RegularFile;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.api.tasks.testing.Test;

/**
 * The tasks for the models in the directory where models go, {@code models} unless {@code
 * proptastic { models = … }} moves it (decisions 36 and 103): {@code proptasticTlc} and {@code
 * proptasticTlcCheck} for the TLA+ specs in {@code models/tla}, {@code proptasticLakeBuild} for the
 * Lake project in {@code models/lean}, and, on every test task, {@code PROPTASTIC_TLC} set to the
 * TLC the plugin fetches, so a failure says which of a spec's invariants the code broke. TLC is
 * fetched only when there's a spec a test follows and neither the build nor the environment gives
 * {@code PROPTASTIC_TLC}.
 */
final class Models {
  private static final String GROUP = "proptastic";

  private final Project project;
  private final Provider<Directory> tla;
  private final Provider<Directory> lean;
  private final Provider<RegularFile> tlc;
  private final Provider<Boolean> specs;
  private final Provider<Boolean> fetched;

  private Models(
      Project project,
      Provider<Map<String, String>> settings,
      Provider<Map<String, String>> outside) {
    this.project = project;
    var root = project.getLayout().getProjectDirectory();
    var models = root.dir(settings.map(set -> set.getOrDefault("PROPTASTIC_MODELS", "models")));
    this.tla = models.map(dir -> dir.dir("tla"));
    this.lean = models.map(dir -> dir.dir("lean"));
    var given =
        settings.zip(
            outside,
            (set, environment) ->
                set.getOrDefault("PROPTASTIC_TLC", environment.getOrDefault("PROPTASTIC_TLC", "")));
    this.specs = tla.map(Models::followed);
    this.tlc = given.filter(path -> !path.isEmpty()).map(root::file).orElse(fetchedJar());
    this.fetched = specs.zip(given, (there, path) -> there && path.isEmpty());
  }

  static void register(
      Project project,
      Provider<Map<String, String>> settings,
      Provider<Map<String, String>> outside) {
    var models = new Models(project, settings, outside);
    var fetch = models.fetch();
    var dump = models.dump(fetch);
    models.graphs(
        "proptasticTlc",
        false,
        dump,
        "Writes the state graph of each spec a stateful test follows beside it,"
            + " models/tla/<M>.dot, to commit.");
    models.graphs(
        "proptasticTlcCheck",
        true,
        dump,
        "Fails when a spec's state graph in models/tla isn't the one TLC dumps.");
    var tasks = project.getTasks();
    tasks.named("check").configure(task -> task.dependsOn("proptasticTlcCheck"));
    var lake = models.lake();
    tasks.withType(Test.class).configureEach(test -> models.tests(test, fetch, lake));
  }

  private TaskProvider<ProptasticTlcFetch> fetch() {
    return project
        .getTasks()
        .register(
            "proptasticTlcFetch",
            ProptasticTlcFetch.class,
            task -> {
              task.setDescription("Fetches TLC " + Tlc.VERSION + " and checks its checksum.");
              task.getJar().set(fetchedJar());
            });
  }

  private TaskProvider<ProptasticTlcDump> dump(TaskProvider<ProptasticTlcFetch> fetch) {
    // lambdas take the providers, never this, which the configuration cache can't keep
    var there = specs;
    var given = tlc;
    var none = project.getObjects().fileProperty();
    var checker = there.flatMap(any -> any ? given : none);
    var sources =
        tla.map(dir -> project.fileTree(dir).matching(files -> files.include("*.tla", "*.cfg")));
    return project
        .getTasks()
        .register(
            "proptasticTlcDump",
            ProptasticTlcDump.class,
            task -> {
              task.setDescription("Dumps the state graph of each spec a stateful test follows.");
              task.onlyIf("a spec in models/tla has a config of its own name", each -> there.get());
              task.dependsOn(fetchedBy(fetch));
              task.getSpecs().set(tla);
              task.getSources().from(sources);
              task.getTlc().set(checker);
              task.getGraphs().set(project.getLayout().getBuildDirectory().dir("proptastic/tlc"));
            });
  }

  private void graphs(
      String name, boolean check, TaskProvider<ProptasticTlcDump> dump, String description) {
    var write = gradle() + "proptasticTlc";
    project
        .getTasks()
        .register(
            name,
            ProptasticTlc.class,
            task -> {
              task.setGroup(GROUP);
              task.setDescription(description);
              task.dependsOn(dump);
              task.getGraphs().set(dump.flatMap(ProptasticTlcDump::getGraphs));
              task.getSpecs().set(tla);
              task.getRoot().set(project.getLayout().getProjectDirectory());
              task.getCheck().set(check);
              task.getWrite().set(write);
              task.getOutputs().upToDateWhen(each -> false);
            });
  }

  private TaskProvider<ProptasticLakeBuild> lake() {
    var leanProject = lean;
    return project
        .getTasks()
        .register(
            "proptasticLakeBuild",
            ProptasticLakeBuild.class,
            task -> {
              task.setGroup(GROUP);
              task.setDescription(
                  "Checks the Lean proofs in models/lean and builds the models tests follow.");
              task.getLakeProject().set(leanProject);
              task.onlyIf(
                  "models/lean is a Lake project",
                  each -> Lake.project(leanProject.get().getAsFile().toPath()));
            });
  }

  /**
   * Each test task: the Lean models built, TLC fetched when it's needed, and set as it starts; it
   * runs again when a spec, its config or its graph changes, as a test reads them.
   */
  private void tests(
      Test test, TaskProvider<ProptasticTlcFetch> fetch, TaskProvider<ProptasticLakeBuild> lake) {
    test.dependsOn(lake);
    test.dependsOn(fetchedBy(fetch));
    test.getInputs()
        .files(lean.map(dir -> project.fileTree(dir.dir(".lake/build/bin"))))
        .withPropertyName("proptastic.leanModels")
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .optional();
    test.getInputs()
        .files(
            tla.map(
                dir -> project.fileTree(dir, files -> files.include("*.tla", "*.cfg", "*.dot"))))
        .withPropertyName("proptastic.tlaModels")
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .optional();
    test.doFirst(
        "proptastic's TLC",
        new TlcForTests(
            fetched.zip(fetchedJar(), (needed, file) -> needed ? file.getAsFile().getPath() : "")));
  }

  /** The fetch, when TLC is needed and nothing gives it, else nothing. */
  private Callable<List<Object>> fetchedBy(TaskProvider<ProptasticTlcFetch> fetch) {
    var needed = fetched;
    return () -> needed.get() ? List.of(fetch) : List.of();
  }

  /** Where the plugin keeps the TLC it fetches. */
  private Provider<RegularFile> fetchedJar() {
    return project.getLayout().getBuildDirectory().file("proptastic/tools/" + Tlc.jarName());
  }

  /** How the build runs one of this project's tasks: {@code ./gradlew :core:}. */
  private String gradle() {
    var wrapper = Files.exists(project.getRootDir().toPath().resolve("gradlew"));
    var path = project.getPath().equals(":") ? "" : project.getPath() + ":";
    return (wrapper ? "./gradlew " : "gradle ") + path;
  }

  /** Whether {@code tla} has a spec a stateful test follows. */
  private static boolean followed(Directory tla) {
    try {
      return !Tlc.specs(tla.getAsFile().toPath()).isEmpty();
    } catch (IOException unreadable) {
      throw new UncheckedIOException(unreadable);
    }
  }

  /** Sets {@code PROPTASTIC_TLC} on the test task as it starts, when the plugin fetched it. */
  // a class, not a record: the configuration cache stores the provider's value, which a record's
  // constructor, taking a provider, can't be given back
  static final class TlcForTests implements Action<Task> {
    private final Provider<String> jar;

    TlcForTests(Provider<String> jar) {
      this.jar = jar;
    }

    @Override
    public void execute(Task task) {
      var path = jar.get();
      if (!path.isEmpty()) {
        ((Test) task).environment("PROPTASTIC_TLC", path);
      }
    }
  }
}
