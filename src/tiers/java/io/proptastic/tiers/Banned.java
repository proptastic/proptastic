package io.proptastic.tiers;

import static java.util.Map.entry;

import com.tngtech.archunit.core.domain.AccessTarget.CodeUnitAccessTarget;
import java.util.Map;
import java.util.Optional;

/**
 * What a unit test may not reach, by any path through the code it calls: a child process, the
 * network or the wall clock (AGENTS.md's "Test tiers"). Each says why, as the failure prints it.
 */
final class Banned {
  private static final String PROCESS = "starts a child process";
  private static final String NETWORK = "opens a network connection";
  private static final String CLOCK = "waits on the wall clock";

  /** Types any use of which is one of those: the JDK's and proptastic's own launchers. */
  private static final Map<String, String> TYPES =
      Map.ofEntries(
          entry("java.lang.ProcessBuilder", PROCESS),
          entry("org.gradle.testkit.runner.GradleRunner", "runs a Gradle build"),
          entry("io.proptastic.TlcProcess", "runs TLC in a child process"),
          entry("io.proptastic.commands.Processes", PROCESS),
          entry("io.proptastic.commands.Worker", "starts fuzz's worker JVM"),
          entry("java.net.Socket", NETWORK),
          entry("java.net.ServerSocket", NETWORK),
          entry("java.net.DatagramSocket", NETWORK),
          entry("java.net.HttpURLConnection", NETWORK),
          entry("java.net.http.HttpClient", NETWORK),
          entry("java.nio.channels.SocketChannel", NETWORK),
          entry("java.nio.channels.ServerSocketChannel", NETWORK));

  /**
   * Methods, by their owner's name and their own, that are one of those whatever they're given. Not
   * {@code InetAddress.getByName}: given an address's text, as the tests give it, it looks nothing
   * up.
   */
  private static final Map<String, String> METHODS =
      Map.ofEntries(
          entry("java.lang.Runtime.exec", PROCESS),
          entry("java.net.URL.openConnection", NETWORK),
          entry("java.net.URL.openStream", NETWORK),
          entry("java.net.InetAddress.getLocalHost", "looks a name up on the network"),
          entry("java.lang.Thread.sleep", "sleeps"),
          entry("java.util.concurrent.TimeUnit.sleep", "sleeps"),
          entry("java.util.concurrent.locks.LockSupport.parkNanos", CLOCK),
          entry("java.util.concurrent.locks.LockSupport.parkUntil", CLOCK));

  private Banned() {}

  /** Why a unit test may not call or refer to the target, if it may not. */
  static Optional<String> why(CodeUnitAccessTarget target) {
    var owner = target.getOwner().getName();
    var type = TYPES.get(owner);
    if (type != null) {
      return Optional.of(type);
    }
    var method = METHODS.get(owner + "." + target.getName());
    if (method != null) {
      return Optional.of(method);
    }
    return timedWait(target) ? Optional.of(CLOCK) : Optional.empty();
  }

  /** {@code wait(millis)} or {@code wait(millis, nanos)}, on any object: a monitor's timed wait. */
  private static boolean timedWait(CodeUnitAccessTarget target) {
    return target.getName().equals("wait") && !target.getRawParameterTypes().isEmpty();
  }
}
