package io.proptastic.agent;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * The packages and classes whose classes are rewritten, and what's added to them: {@code
 * -javaagent:proptastic-agent.jar=com/example/,org/acme/Ledger;points,coverage}. A package holds
 * every class under it, a class itself and its nested classes. Dots are read as slashes. Without
 * modes, switch points alone, as before coverage was added.
 */
public record Scope(List<String> names, Set<Mode> modes) {
  /** What the rewriter adds: switch points for {@code .threads(n)}, coverage probes for fuzz. */
  public enum Mode {
    /** Switch points, where {@code .threads(n)} may switch threads. */
    POINTS,
    /** Coverage probes, for fuzz's search. */
    COVERAGE
  }

  /** Copies {@code names} and {@code modes}, so the scope can't change once it's made. */
  public Scope {
    names = List.copyOf(names);
    modes = Set.copyOf(modes);
  }

  /** The packages, comma-separated, then after a {@code ;} the modes, comma-separated. */
  public static Scope of(String argument) {
    int semicolon = argument.indexOf(';');
    var packages = semicolon < 0 ? argument : argument.substring(0, semicolon);
    var modes = semicolon < 0 ? "" : argument.substring(semicolon + 1);
    return new Scope(names(packages), modes(modes));
  }

  private static List<String> names(String given) {
    return Arrays.stream(given.split(","))
        .map(String::strip)
        .filter(name -> !name.isEmpty())
        .map(Scope::name)
        .toList();
  }

  /**
   * One name as the scope keeps it: a package ending in {@code /}, a class without. A name ending
   * in {@code /}, {@code .} or {@code .*} is a package; else one whose last part starts with a
   * capital, as a class's does, {@code com/example/Foo}, is that class; else a package.
   */
  private static String name(String given) {
    var name = given.replace('.', '/');
    if (name.endsWith("/*")) {
      return name.substring(0, name.length() - 1);
    }
    if (name.endsWith("/")) {
      return name;
    }
    var last = name.substring(name.lastIndexOf('/') + 1);
    return Character.isUpperCase(last.codePointAt(0)) ? name : name + "/";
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

  /** Whether {@code internalName}, {@code com/example/Counter}, is one of the scope's classes. */
  public boolean holds(String internalName) {
    return matching(internalName).isPresent();
  }

  /** The first of the names that holds {@code internalName}, if one does. */
  public Optional<String> matching(String internalName) {
    return names.stream().filter(name -> holds(name, internalName)).findFirst();
  }

  /** Whether {@code name}, a package or a class, holds the class {@code internalName}. */
  private static boolean holds(String name, String internalName) {
    if (name.endsWith("/")) {
      return internalName.startsWith(name);
    }
    return internalName.equals(name) || internalName.startsWith(name + "$");
  }

  /** Whether {@code mode} is one of the modes asked for. */
  public boolean adds(Mode mode) {
    return modes.contains(mode);
  }
}
