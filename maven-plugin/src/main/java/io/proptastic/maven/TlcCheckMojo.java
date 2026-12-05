package io.proptastic.maven;

import java.io.IOException;
import java.nio.file.Files;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;

/**
 * {@code proptastic:tlc-check}, at {@code verify}: fails until each spec's state graph in {@code
 * models/tla} is the one TLC dumps, so a spec and the graph its tests follow can't drift apart
 * (decision 103).
 */
@Mojo(name = "tlc-check", defaultPhase = LifecyclePhase.VERIFY, threadSafe = true)
public class TlcCheckMojo extends TlcMojo {
  @Override
  public void execute() throws MojoExecutionException, MojoFailureException {
    try {
      var drifted = drifted(models().resolve("tla"));
      if (drifted.isEmpty()) {
        return;
      }
      boolean one = drifted.size() == 1;
      var maven = Files.exists(base().resolve("mvnw")) ? "./mvnw" : "mvn";
      throw new MojoFailureException(
          "proptastic: "
              + String.join(", ", drifted)
              + (one ? " isn't the graph" : " aren't the graphs")
              + " TLC dumps from the spec: "
              + maven
              + " proptastic:tlc writes "
              + (one ? "it" : "them")
              + " again, to commit");
    } catch (IOException | IllegalArgumentException failed) {
      throw new MojoExecutionException("proptastic: " + failed.getMessage(), failed);
    }
  }
}
