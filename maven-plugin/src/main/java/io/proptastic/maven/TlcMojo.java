package io.proptastic.maven;

import io.proptastic.commands.Tlc;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;

/**
 * {@code proptastic:tlc}: model-checks each spec a stateful test follows, a {@code
 * models/tla/<M>.tla} with a {@code <M>.cfg} beside it, and writes its state graph beside it,
 * {@code models/tla/<M>.dot}, to commit (decision 103).
 */
@Mojo(name = "tlc", threadSafe = true)
public class TlcMojo extends ModelsMojo {
  @Override
  public void execute() throws MojoExecutionException, MojoFailureException {
    var tla = models().resolve("tla");
    try {
      for (var module : Tlc.specs(tla)) {
        var committed = tla.resolve(module + ".dot");
        Files.copy(dumped(tla, module), committed, StandardCopyOption.REPLACE_EXISTING);
        getLog().info("proptastic: wrote " + relative(committed));
      }
    } catch (IOException | IllegalArgumentException failed) {
      throw new MojoExecutionException("proptastic: " + failed.getMessage(), failed);
    }
  }

  /** Spec {@code module}'s graph as TLC dumps it, in {@code target/proptastic/tlc}. */
  Path dumped(Path tla, String module) throws IOException, MojoExecutionException {
    var java = Path.of(System.getProperty("java.home"), "bin", "java");
    var work = target().resolve("proptastic/tlc").resolve(module);
    return new Tlc.Checker(java, tlc()).dump(tla, module, work);
  }

  /** {@code file} from the module's directory, as a person names it. */
  String relative(Path file) {
    return base().relativize(file).toString().replace('\\', '/');
  }

  /** The specs whose committed graph isn't the one TLC dumps. */
  List<String> drifted(Path tla) throws IOException, MojoExecutionException {
    var drifted = new ArrayList<String>();
    for (var module : Tlc.specs(tla)) {
      var committed = tla.resolve(module + ".dot");
      if (!Tlc.same(dumped(tla, module), committed)) {
        drifted.add(relative(committed));
      }
    }
    return drifted;
  }
}
