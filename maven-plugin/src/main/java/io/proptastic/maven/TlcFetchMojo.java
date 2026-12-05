package io.proptastic.maven;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;

/**
 * {@code proptastic:tlc-fetch}: fetches TLC at the version the plugin pins, and checks its
 * checksum, so the tests have it as {@code PROPTASTIC_TLC} (decision 103).
 */
@Mojo(name = "tlc-fetch", defaultPhase = LifecyclePhase.PROCESS_TEST_CLASSES, threadSafe = true)
public class TlcFetchMojo extends ModelsMojo {
  @Override
  public void execute() throws MojoExecutionException {
    tlc();
  }
}
