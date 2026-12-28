package io.proptastic;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** How TLC is run for a stateful test that follows a spec. */
class TlcProcessTest {
  @Test
  void tlcCopiesItsModulesIntoTheRunsOwnFolder() {
    var work = Path.of("work");
    var command = TlcProcess.command("tla2tools.jar", Path.of("models"), work, "Counter");
    var main = command.indexOf("tlc2.TLC");
    // Before the main class, where java reads it as its own.
    assertThat(command.subList(0, main))
        .contains("-Djava.io.tmpdir=" + work.toAbsolutePath(), "-DTLA-Library=models");
  }
}
