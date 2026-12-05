package io.proptastic.maven;

import io.proptastic.commands.Tlc;
import java.io.IOException;
import java.nio.file.Path;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;
import org.jspecify.annotations.Nullable;

/**
 * What the model goals share: where models go, {@code models} unless the configuration's {@code
 * models} moves it, and TLC, the configuration's {@code tlc} or the one the plugin fetches into
 * {@code target/proptastic/tools} (decisions 36 and 103).
 */
abstract class ModelsMojo extends AbstractMojo {
  @Parameter(defaultValue = "${project}", readonly = true, required = true)
  @Nullable MavenProject project;

  @Parameter(property = "proptastic.models")
  @Nullable String models;

  @Parameter(property = "proptastic.tlc")
  @Nullable String tlc;

  private MavenProject module() {
    var module = project;
    if (module == null) {
      throw new IllegalStateException("Maven gives every goal its project");
    }
    return module;
  }

  /** The module's directory. */
  Path base() {
    return module().getBasedir().toPath();
  }

  /** The directory where models go. */
  Path models() {
    var where = models;
    return base().resolve(where == null || where.isBlank() ? "models" : where.strip());
  }

  /** Where the module's build output goes, {@code target}. */
  Path target() {
    return Path.of(module().getBuild().getDirectory());
  }

  /** TLC: the configuration's, or the plugin's, fetched when it isn't there yet. */
  Path tlc() throws MojoExecutionException {
    var given = tlc;
    if (given != null && !given.isBlank()) {
      return base().resolve(given.strip());
    }
    try {
      return Tlc.fetch(Models.fetched(target()));
    } catch (IOException failed) {
      throw new MojoExecutionException(
          "proptastic: couldn't fetch TLC " + Tlc.VERSION + ": " + failed.getMessage(), failed);
    }
  }
}
