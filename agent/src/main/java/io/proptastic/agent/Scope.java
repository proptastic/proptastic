package io.proptastic.agent;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The packages whose classes are rewritten, by their internal names' prefixes, and what's added to
 * them: {@code -javaagent:proptastic-agent.jar=com/example/,org/acme/;points,coverage}. Dots are
 * read as slashes. Without modes, switch points alone, as before coverage was added.
 */
public record Scope(List<String> packages, Set<Mode> modes) {
  /** What the rewriter adds: switch points for {@code .threads(n)}, coverage probes for fuzz. */
  public enum Mode {
    POINTS,
    COVERAGE
  }

  public Scope {
    packages = List.copyOf(packages);
    modes = Set.copyOf(modes);
  }

  /** The packages, comma-separated, then after a {@code ;} the modes, comma-separated. */
  public static Scope of(String argument) {
    int semicolon = argument.indexOf(';');
    var packages = semicolon < 0 ? argument : argument.substring(0, semicolon);
    var modes = semicolon < 0 ? "" : argument.substring(semicolon + 1);
    return new Scope(prefixes(packages), modes(modes));
  }

  private static List<String> prefixes(String packages) {
    return Arrays.stream(packages.split(","))
        .map(String::strip)
        .filter(prefix -> !prefix.isEmpty())
        .map(prefix -> prefix.replace('.', '/'))
        .map(prefix -> prefix.endsWith("/") ? prefix : prefix + "/")
        .toList();
  }

  private static Set<Mode> modes(String modes) {
    var named = EnumSet.noneOf(Mode.class);
    for (var each : modes.split(",", -1)) {
      if (!each.isBlank()) {
        named.add(Mode.valueOf(each.strip().toUpperCase(Locale.ROOT)));
      }
    }
    return named.isEmpty() ? EnumSet.of(Mode.POINTS) : named;
  }

  /** Whether {@code internalName}, {@code com/example/Counter}, is in one of the packages. */
  public boolean holds(String internalName) {
    return packages.stream().anyMatch(internalName::startsWith);
  }

  /** Whether {@code mode} is one of the modes asked for. */
  public boolean adds(Mode mode) {
    return modes.contains(mode);
  }
}
