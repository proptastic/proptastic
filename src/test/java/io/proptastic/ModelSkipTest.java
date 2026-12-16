package io.proptastic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.proptastic.ModelSkip.Framework;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.opentest4j.TestAbortedException;

/**
 * A property whose Lean model can't start is skipped as its test framework skips a test (decision
 * 179, E35): the framework is the one on the stack, and its skip says the line.
 */
class ModelSkipTest {
  private static final String LINE =
      "proptastic: reserves skipped: couldn't start the Lean model TradingDesk,"
          + " models/lean/.lake/build/bin/trading-desk: run `lake build` in models/lean, or set"
          + " PROPTASTIC_MODEL_UNAVAILABLE_SKIP=off to fail instead";

  @Test
  void theLineNamesTheTestTheModelItsProgramAndHowToBuildIt() {
    var unavailable =
        new Model.Unavailable(
            "TradingDesk",
            "models/lean/.lake/build/bin/trading-desk",
            "run `lake build` in models/lean",
            new IOException("error=2, No such file or directory"));
    assertThat(unavailable.line("reserves")).isEqualTo(LINE);
  }

  @Test
  void testNgIsTestNgOnTheJUnitPlatformOrNot() {
    assertThat(ModelSkip.running(List.of("org.testng.TestRunner", "org.junit.platform.Launcher")))
        .contains(Framework.TESTNG);
  }

  @Test
  void jUnit4IsJUnit4UnderTheVintageEngineToo() {
    assertThat(ModelSkip.running(List.of("org.junit.runners.ParentRunner")))
        .contains(Framework.JUNIT4);
    assertThat(
            ModelSkip.running(
                List.of(
                    "org.junit.internal.runners.statements.InvokeMethod", "org.junit.platform.X")))
        .contains(Framework.JUNIT4);
  }

  @Test
  void jUnit5KotestAndSpockAreTheJUnitPlatform() {
    for (var runner :
        List.of(
            "org.junit.platform.engine.support.hierarchical.NodeTestTask",
            "io.kotest.engine.TestEngine",
            "org.spockframework.runtime.SpockNode")) {
      assertThat(ModelSkip.running(List.of("com.example.ShopTest", runner)))
          .as(runner)
          .contains(Framework.PLATFORM);
    }
  }

  @Test
  void aPlainMainIsNoFramework() {
    assertThat(ModelSkip.running(List.of("com.example.Shop", "java.lang.Thread"))).isEmpty();
  }

  @Test
  void eachFrameworksSkipIsAnAssumptionThatFailed() {
    assertThat(Framework.TESTNG.skip()).isEqualTo("org.testng.SkipException");
    assertThat(Framework.JUNIT4.skip()).isEqualTo("org.junit.AssumptionViolatedException");
    assertThat(Framework.PLATFORM.skip()).isEqualTo("org.opentest4j.TestAbortedException");
  }

  @Test
  void theSkipSaysTheLine() {
    var loader = ModelSkipTest.class.getClassLoader();
    assertThat(ModelSkip.thrown(Framework.PLATFORM, LINE, loader))
        .hasValueSatisfying(
            skip -> assertThat(skip).isInstanceOf(TestAbortedException.class).hasMessage(LINE));
  }

  @Test
  void aSkipThatIsntOnTheClassPathIsNone() {
    var loader = ModelSkipTest.class.getClassLoader();
    assertThat(ModelSkip.thrown(Framework.TESTNG, LINE, loader)).isEmpty();
  }

  @Test
  void underJUnitTheLineIsSaidAndTheTestAborted() {
    var was = System.out;
    var bytes = new ByteArrayOutputStream();
    System.setOut(new PrintStream(bytes, true, StandardCharsets.UTF_8));
    try {
      assertThatThrownBy(() -> ModelSkip.skip(LINE))
          .isInstanceOf(TestAbortedException.class)
          .hasMessage(LINE);
    } finally {
      System.setOut(was);
    }
    assertThat(bytes.toString(StandardCharsets.UTF_8)).isEqualTo(LINE + System.lineSeparator());
  }

  /** What {@code skipping} printed while it ran. */
  private static String printed(Runnable skipping) {
    var was = System.out;
    var bytes = new ByteArrayOutputStream();
    System.setOut(new PrintStream(bytes, true, StandardCharsets.UTF_8));
    try {
      skipping.run();
    } finally {
      System.setOut(was);
    }
    return bytes.toString(StandardCharsets.UTF_8);
  }

  @Test
  void inAPlainMainTheLineIsAllAndThePropertyReturns() {
    assertThat(printed(() -> ModelSkip.skip(LINE, List.of(ModelSkipTest.class, Thread.class))))
        .isEqualTo(LINE + System.lineSeparator());
  }

  @Test
  void theSkipIsLoadedByTheFrameworksOwnClassLoader() {
    var stack =
        List.<Class<?>>of(String.class, org.junit.platform.commons.annotation.Testable.class);
    printed(() ->
        assertThatThrownBy(() -> ModelSkip.skip(LINE, stack))
            .isInstanceOf(TestAbortedException.class)
            .hasMessage(LINE));
  }
}
