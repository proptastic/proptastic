package io.proptastic.agent;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/**
 * The agent on JDK 17, the oldest a project using proptastic can have, below the 24 its rewriter
 * needs: the JVM starts, nothing is rewritten, and the agent says why, as the agent's reference
 * page promises.
 */
class OlderJdkTest {
  @Test
  void anOlderJdkStartsAndIsToldNothingIsRewritten() throws IOException, InterruptedException {
    var java = System.getProperty("jdk17.java");
    var command =
        List.of(
            java,
            "-javaagent:" + System.getProperty("agent.jar") + "=io/proptastic/board/",
            "-version");
    var process = new ProcessBuilder(command).start();
    process.getInputStream().readAllBytes();
    var errors = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
    assertThat(process.waitFor(1, TimeUnit.MINUTES)).isTrue();
    assertThat(errors)
        .startsWith(
            "proptastic agent: no rewriter runs on JDK 17, which needs 24 or later;"
                + " none are rewritten\n")
        .doesNotContain("Error");
    assertThat(process.exitValue()).isZero();
  }
}
