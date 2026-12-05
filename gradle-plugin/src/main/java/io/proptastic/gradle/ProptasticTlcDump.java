package io.proptastic.gradle;

import io.proptastic.commands.Tlc;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

/**
 * Model-checks each spec in {@code models/tla} a stateful test follows, a {@code <M>.tla} with a
 * {@code <M>.cfg} beside it, and dumps its state graph into the build, {@code <M>.dot}, which
 * {@code proptasticTlc} writes beside the spec and {@code proptasticTlcCheck} compares with the one
 * there. A spec with more states than a graph worth committing gets none.
 */
@CacheableTask
public abstract class ProptasticTlcDump extends DefaultTask {
  /** Where the specs are, {@code models/tla}. */
  @Internal
  public abstract DirectoryProperty getSpecs();

  /** The specs and configs, so a change to one dumps the graphs again. */
  @InputFiles
  @PathSensitive(PathSensitivity.RELATIVE)
  public abstract ConfigurableFileCollection getSources();

  /** TLC's {@code tla2tools.jar}, when there's a spec to check. */
  @InputFile
  @Optional
  @PathSensitive(PathSensitivity.NONE)
  public abstract RegularFileProperty getTlc();

  /** Where each graph is dumped, {@code <M>.dot}. */
  @OutputDirectory
  public abstract DirectoryProperty getGraphs();

  @TaskAction
  void dump() {
    var tla = getSpecs().get().getAsFile().toPath();
    var graphs = getGraphs().get().getAsFile().toPath();
    var java = Path.of(System.getProperty("java.home"), "bin", "java");
    try {
      delete(graphs);
      var checker = new Tlc.Checker(java, getTlc().get().getAsFile().toPath());
      for (var module : Tlc.specs(tla)) {
        var dot = checker.dump(tla, module, graphs.resolve("work").resolve(module));
        if (dot.isPresent()) {
          Files.copy(dot.get(), graphs.resolve(module + ".dot"));
        }
      }
    } catch (IOException | IllegalArgumentException failed) {
      throw new GradleException("proptastic: " + failed.getMessage(), failed);
    }
  }

  private static void delete(Path directory) throws IOException {
    if (!Files.exists(directory)) {
      return;
    }
    try (var walk = Files.walk(directory)) {
      for (var path : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
        if (!path.equals(directory)) {
          Files.delete(path);
        }
      }
    }
  }
}
