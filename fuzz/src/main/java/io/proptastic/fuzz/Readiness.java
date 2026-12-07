package io.proptastic.fuzz;

import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Optional;

/**
 * Whether this JVM can search: the agent adding coverage, on a JDK it runs on, with JUnit's
 * Launcher on the class path. The worker's first line says so, {@code READY} or {@code NOT-READY}.
 */
record Readiness(boolean ready, String line) {
  /** The first JDK the agent's rewriter runs on. */
  static final int AGENT_JDK = 24;

  static Readiness of(String version) {
    int jdk = Runtime.version().feature();
    if (jdk < AGENT_JDK) {
      return not("the test JDK is " + jdk + ", and the agent needs " + AGENT_JDK + " or later");
    }
    var modes = agentModes(ManagementFactory.getRuntimeMXBean().getInputArguments());
    if (modes.isEmpty()) {
      return not(
          "no proptastic-agent on this JVM: start it with"
              + " -javaagent:proptastic-agent.jar=<packages>;points,coverage");
    }
    if (!modes.get().contains("coverage")) {
      return not("the agent adds no coverage: put ;coverage after its packages");
    }
    if (!launcher()) {
      return not("no JUnit Platform Launcher on the class path");
    }
    return ready(version, jdk, modes.get());
  }

  /** {@code READY <version> 1 <jdk> <agent modes> tries}. */
  private static Readiness ready(String version, int jdk, String modes) {
    var fields = List.of(version, Protocol.VERSION, Integer.toString(jdk), modes, Protocol.TRIES);
    return new Readiness(true, "READY\t" + String.join("\t", fields));
  }

  private static Readiness not(String why) {
    return new Readiness(false, "NOT-READY\t" + why);
  }

  /**
   * The agent's modes, {@code points,coverage}, from its {@code -javaagent} argument, if it's on.
   */
  static Optional<String> agentModes(List<String> arguments) {
    return arguments.stream()
        .filter(
            argument -> argument.startsWith("-javaagent:") && argument.contains("proptastic-agent"))
        .findFirst()
        .map(
            argument -> {
              int semicolon = argument.indexOf(';');
              return semicolon < 0 ? "points" : argument.substring(semicolon + 1);
            });
  }

  private static boolean launcher() {
    try {
      Class.forName("org.junit.platform.launcher.core.LauncherFactory");
      return true;
    } catch (ClassNotFoundException missing) {
      return false;
    }
  }
}
