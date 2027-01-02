package io.proptastic.gradle;

import io.proptastic.commands.Doctor;
import io.proptastic.commands.Failure;
import io.proptastic.commands.Run;
import java.time.Clock;
import java.time.ZoneId;
import java.util.Optional;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;
import org.jspecify.annotations.Nullable;

/**
 * {@code proptasticDoctor}: what's wrong with how the project uses proptastic, and what its last
 * run says of its properties, as {@code proptastic doctor} says it (decision 228). It reads files,
 * so it depends on no test task: nothing is compiled and no test runs. The build fails only when
 * something is broken.
 */
@DisableCachingByDefault(because = "it reads what the last run left")
public abstract class ProptasticDoctor extends DefaultTask {
  private transient @Nullable Prepared prepared;

  /** What the answer was set up with, as the task graph was ready. */
  private record Prepared(Doctor doctor, Run.Where where, java.nio.file.Path project) {}

  static void register(Project project) {
    var doctor =
        project
            .getTasks()
            .register(
                "proptasticDoctor",
                ProptasticDoctor.class,
                task -> {
                  task.setGroup("proptastic");
                  task.setDescription(
                      "Says what's wrong with the project's setup and properties, and what fixes"
                          + " each.");
                  task.getOutputs().upToDateWhen(each -> false);
                  task.notCompatibleWithConfigurationCache("it reads the settings as it's set up");
                });
    project
        .getGradle()
        .getTaskGraph()
        .whenReady(graph -> {
          if (graph.hasTask(doctor.get())) {
            doctor.get().prepare(project);
          }
        });
  }

  private void prepare(Project project) {
    var options = Asked.of("doctor", project.getProviders());
    var where = ProptasticRun.where(project);
    var extension = project.getExtensions().getByType(ProptasticExtension.class);
    var setup =
        new Doctor.Setup(
            Asked.environment(),
            ProptasticPlugin.settings(project, extension).get(),
            "the proptastic block",
            Optional.empty());
    var said = ProptasticRun.Said.of(options, ProptasticRun.spelling(project));
    prepared =
        new Prepared(
            new Doctor(said, setup, where.cwd(), Clock.system(ZoneId.systemDefault())),
            where,
            project.getRootDir().toPath());
  }

  @TaskAction
  void answer() {
    var ready = prepared;
    if (ready == null) {
      throw new GradleException(
          "proptastic: proptasticDoctor wasn't set up as the task graph was ready");
    }
    Run.Answer answer;
    try {
      answer = ready.doctor().answer(ready.where().modules(), ready.project());
    } catch (Failure failure) {
      throw new GradleException(failure.rendered().strip(), failure);
    }
    getLogger().quiet(answer.stdout().stripTrailing());
    if (answer.exit() != 0) {
      throw new GradleException("proptastic: something is broken, as doctor says");
    }
  }
}
