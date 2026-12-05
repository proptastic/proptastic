package io.proptastic.gradle;

import io.proptastic.commands.Tlc;
import java.io.IOException;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

/** Fetches TLC, the TLA+ model checker, at the version the plugin pins, and checks its checksum. */
@DisableCachingByDefault(because = "it downloads a pinned jar, quicker than a cache would")
public abstract class ProptasticTlcFetch extends DefaultTask {
  /** Where the jar goes, {@code build/proptastic/tools/tla2tools-<version>.jar}. */
  @OutputFile
  public abstract RegularFileProperty getJar();

  @TaskAction
  void fetch() {
    try {
      Tlc.fetch(getJar().get().getAsFile().toPath());
    } catch (IOException failed) {
      throw new GradleException(
          "proptastic: couldn't fetch TLC " + Tlc.VERSION + ": " + failed.getMessage(), failed);
    }
  }
}
