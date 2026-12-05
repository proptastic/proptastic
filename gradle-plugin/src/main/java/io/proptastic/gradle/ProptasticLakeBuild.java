package io.proptastic.gradle;

import io.proptastic.commands.Lake;
import java.io.IOException;
import java.nio.file.Path;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

/**
 * {@code proptasticLakeBuild}: {@code lake build} in {@code models/lean}, which checks the proofs
 * and builds the programs {@code lean(…)} runs, once for each change to the sources. Without Lean
 * it says how to install it and builds nothing: the build goes on, and a property that follows a
 * model that isn't built fails, naming how to build it, as it always does.
 */
@DisableCachingByDefault(because = "Lake keeps its own build, and a stamp of the sources it built")
public abstract class ProptasticLakeBuild extends DefaultTask {
  /** The Lake project, {@code models/lean}. */
  @Internal
  public abstract DirectoryProperty getLakeProject();

  @TaskAction
  void build() {
    var project = getLakeProject().get().getAsFile().toPath();
    var lake = Lake.find(System.getenv(), Path.of(System.getProperty("user.home")));
    if (lake.isEmpty()) {
      getLogger().warn(Lake.missing(project));
      return;
    }
    try {
      var built = Lake.build(lake.get(), project);
      if (built.ran()) {
        getLogger().lifecycle(built.output().strip());
      } else {
        getLogger().info("proptastic: the Lean models are built from these sources already");
      }
    } catch (IOException failed) {
      throw new GradleException("proptastic: " + failed.getMessage(), failed);
    }
  }
}
