package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opentest4j.TestAbortedException;

/**
 * A property whose Lean model can't start is skipped where {@code
 * PROPTASTIC_MODEL_UNAVAILABLE_SKIP} is on (decision 179), and fails as before where it's off; a
 * {@code command(…)} that can't start, and a Lean model that starts and then stops, fail either
 * way. Each test sets the switch, so the run's own {@code CI} can't choose for it.
 */
class UnbuiltModelTest {
  @TempDir Path dir;

  private Path lean;

  @BeforeEach
  void whereModelsGo() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.DIR, dir.resolve("out").toString());
    System.setProperty(Setting.MODELS.property(), dir.resolve("models").toString());
    lean = dir.resolve("models").resolve("lean");
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.DIR);
    System.clearProperty(Setting.MODELS.property());
    System.clearProperty(Setting.MODEL_UNAVAILABLE_SKIP.property());
  }

  private static void skipping(String said) {
    System.setProperty(Setting.MODEL_UNAVAILABLE_SKIP.property(), said);
  }

  private static Property1<Long> reserves() {
    return forAll(longs()).seed(0x5eed);
  }

  /** What {@code property} printed while it ran. */
  private static String printed(Runnable property) {
    var was = System.out;
    var bytes = new ByteArrayOutputStream();
    System.setOut(new PrintStream(bytes, true, StandardCharsets.UTF_8));
    try {
      property.run();
    } finally {
      System.setOut(was);
    }
    return bytes.toString(StandardCharsets.UTF_8);
  }

  @Test
  void anUnbuiltLeanModelSkipsThePropertyNamingItAndLakeBuild() {
    skipping("on");
    var tried = new int[1];
    var expected =
        "proptastic: anUnbuiltLeanModelSkipsThePropertyNamingItAndLakeBuild skipped: couldn't"
            + " start the Lean model TradingDesk, "
            + lean.resolve(".lake/build/bin/trading-desk")
            + ": run `lake build` in "
            + lean
            + ", or set PROPTASTIC_MODEL_UNAVAILABLE_SKIP=off to fail instead";
    var said =
        printed(() ->
            assertThatThrownBy(() ->
                    reserves()
                        .follows(
                            lean("TradingDesk"),
                            held -> {
                              tried[0]++;
                              return held;
                            }))
                .isInstanceOf(TestAbortedException.class)
                .hasMessage(expected));
    assertThat(said).isEqualTo(expected + System.lineSeparator());
    assertThat(tried[0]).as("tries").isZero();
    assertThat(dir.resolve("out").resolve("events")).as("no event").doesNotExist();
  }

  @Test
  void offAnUnbuiltLeanModelFailsAsBefore() {
    skipping("off");
    assertThatThrownBy(() -> reserves().follows(lean("TradingDesk"), held -> held))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage(
            "couldn't start the model %s: run `lake build` in %s",
            lean.resolve(".lake/build/bin/trading-desk"), lean);
  }

  @Test
  void aCommandThatCantStartFailsEvenWhereLeanSkips() {
    skipping("on");
    var missing = dir.resolve("no-such-model").toString();
    assertThatThrownBy(() -> reserves().follows(command(missing), held -> held))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("couldn't start the model " + missing);
  }

  @Test
  void aLeanModelThatStartsAndStopsFailsEvenWhereAnUnbuiltOneSkips() throws IOException {
    skipping("on");
    var bin = Files.createDirectories(lean.resolve(".lake/build/bin"));
    var program = bin.resolve("trading-desk");
    Files.writeString(program, "#!/bin/sh\nexit 3\n");
    Files.setPosixFilePermissions(program, PosixFilePermissions.fromString("rwxr-xr-x"));
    assertThatThrownBy(() -> reserves().follows(lean("TradingDesk"), held -> held))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("the model stopped without a word");
  }
}
