package io.proptastic.maven;

import io.proptastic.commands.Lake;
import java.io.IOException;
import java.nio.file.Path;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;

/**
 * {@code proptastic:lake-build}: {@code lake build} in {@code models/lean}, which checks the proofs
 * and builds the programs {@code lean(…)} runs, once for each change to the sources. Without Lean
 * it says how to install it and builds nothing; a property that follows a model that isn't built
 * still fails, naming how to build it (decision 103).
 */
@Mojo(name = "lake-build", defaultPhase = LifecyclePhase.PROCESS_TEST_CLASSES, threadSafe = true)
public class LakeBuildMojo extends ModelsMojo {
  @Override
  public void execute() throws MojoExecutionException {
    var lean = models().resolve("lean");
    if (!Lake.project(lean)) {
      return;
    }
    var lake = Lake.find(System.getenv(), Path.of(System.getProperty("user.home")));
    if (lake.isEmpty()) {
      getLog().warn(Lake.missing(lean));
      return;
    }
    try {
      var built = Lake.build(lake.get(), lean);
      if (built.ran()) {
        getLog().info(built.output().strip());
      }
    } catch (IOException failed) {
      throw new MojoExecutionException("proptastic: " + failed.getMessage(), failed);
    }
  }
}
