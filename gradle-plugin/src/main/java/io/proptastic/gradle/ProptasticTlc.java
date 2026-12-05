package io.proptastic.gradle;

import io.proptastic.commands.Tlc;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

/**
 * {@code proptasticTlc} writes each spec's state graph beside it, {@code models/tla/<M>.dot}, to be
 * committed; {@code proptasticTlcCheck}, which {@code check} runs, fails until the one there is the
 * graph TLC dumps, so a spec and the graph its tests follow can't drift apart. A spec with more
 * states than a graph worth committing has none, and says so.
 */
@DisableCachingByDefault(because = "it copies or compares a few small files")
public abstract class ProptasticTlc extends DefaultTask {
  /** The graphs TLC dumped. */
  @Internal
  public abstract DirectoryProperty getGraphs();

  /** Where the specs are, {@code models/tla}. */
  @Internal
  public abstract DirectoryProperty getSpecs();

  /** The project's directory, which the paths it says are from. */
  @Internal
  public abstract DirectoryProperty getRoot();

  /** Whether it only checks the graphs there, rather than writing them. */
  @Input
  public abstract Property<Boolean> getCheck();

  /** How the build writes the task that writes them, for the failure: {@code ./gradlew …}. */
  @Input
  public abstract Property<String> getWrite();

  private String relative(java.nio.file.Path file) {
    return getRoot().get().getAsFile().toPath().relativize(file).toString().replace('\\', '/');
  }

  @TaskAction
  void graphs() {
    var tla = getSpecs().get().getAsFile().toPath();
    var graphs = getGraphs().get().getAsFile().toPath();
    try {
      var drifted = new ArrayList<String>();
      for (var module : Tlc.specs(tla)) {
        var dumped = graphs.resolve(module + ".dot");
        var committed = tla.resolve(module + ".dot");
        if (!getCheck().get()) {
          written(dumped, committed, tla.resolve(module + ".tla"));
        } else if (Files.exists(dumped) ? !Tlc.same(dumped, committed) : Files.exists(committed)) {
          drifted.add(relative(committed));
        }
      }
      if (!drifted.isEmpty()) {
        throw new GradleException(drifted(drifted));
      }
    } catch (IOException failed) {
      throw new GradleException("proptastic: " + failed.getMessage(), failed);
    }
  }

  /**
   * Writes the graph TLC dumped over the committed one; with none, as the spec has too many states,
   * deletes the committed one and says why.
   */
  private void written(
      java.nio.file.Path dumped, java.nio.file.Path committed, java.nio.file.Path spec)
      throws IOException {
    if (Files.exists(dumped)) {
      Files.copy(dumped, committed, StandardCopyOption.REPLACE_EXISTING);
      getLogger().lifecycle("proptastic: wrote " + relative(committed));
      return;
    }
    if (Files.deleteIfExists(committed)) {
      getLogger().lifecycle("proptastic: deleted " + relative(committed));
    }
    getLogger().lifecycle(Tlc.undumped(relative(spec)));
  }

  /** Which graphs aren't TLC's, and the task that writes them again. */
  private String drifted(List<String> drifted) {
    boolean one = drifted.size() == 1;
    return "proptastic: "
        + String.join(", ", drifted)
        + (one ? " isn't the graph" : " aren't the graphs")
        + " TLC dumps from the spec: "
        + getWrite().get()
        + " writes "
        + (one ? "it" : "them")
        + " again, to commit";
  }
}
