package io.proptastic.agent;

import java.util.Arrays;
import java.util.List;

/**
 * The packages whose classes are rewritten, by their internal names' prefixes: {@code com/example/}
 * from {@code -javaagent:proptastic-agent.jar=com/example/,org/acme/}. Dots are read as slashes.
 */
public record Scope(List<String> packages) {
  public Scope {
    packages = List.copyOf(packages);
  }

  /** The packages the agent's argument names, comma-separated; none for an empty one. */
  public static Scope of(String argument) {
    return new Scope(
        Arrays.stream(argument.split(","))
            .map(String::strip)
            .filter(prefix -> !prefix.isEmpty())
            .map(prefix -> prefix.replace('.', '/'))
            .map(prefix -> prefix.endsWith("/") ? prefix : prefix + "/")
            .toList());
  }

  /** Whether {@code internalName}, {@code com/example/Counter}, is in one of the packages. */
  public boolean holds(String internalName) {
    return packages.stream().anyMatch(internalName::startsWith);
  }
}
