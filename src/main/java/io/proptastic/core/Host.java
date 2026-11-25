package io.proptastic.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * The build tool running the tests, sniffed from the test JVM, so a failure can print the exact
 * command that runs this one test again: a Gradle test worker, or Maven's Surefire. Otherwise
 * there's no rerun line, only the seed.
 */
public final class Host {
  private Host() {}

  /** The command that runs {@code caller}'s test alone, without the seed. */
  public static Optional<String> command(Caller caller) {
    var type = caller.type();
    var pkg = type.getPackageName();
    var simple = pkg.isEmpty() ? type.getName() : type.getName().substring(pkg.length() + 1);
    if (System.getProperty("org.gradle.test.worker") != null) {
      var gradle = Files.exists(Path.of("gradlew")) ? "./gradlew" : "gradle";
      return Optional.of("%s test --tests '%s.%s'".formatted(gradle, simple, caller.name()));
    }
    if (System.getProperty("surefire.real.class.path") != null
        || System.getProperty("surefire.test.class.path") != null) {
      var maven = Files.exists(Path.of("mvnw")) ? "./mvnw" : "mvn";
      return Optional.of("%s test -Dtest='%s#%s'".formatted(maven, simple, caller.name()));
    }
    return Optional.empty();
  }
}
