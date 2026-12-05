package io.proptastic.agent;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which of the scope's names a loaded class has matched, so a name that matched none, a class
 * misspelt or a package named as a class, is said once when the JVM ends, not left to rewrite
 * nothing in silence.
 */
final class Seen {
  private final Scope scope;
  private final Set<String> matched = ConcurrentHashMap.newKeySet();

  Seen(Scope scope) {
    this.scope = scope;
  }

  /** Notes that {@code internalName}, {@code com/example/Counter}, loaded. */
  void loaded(String internalName) {
    scope.matching(internalName).ifPresent(matched::add);
  }

  /** The scope's names no class loaded so far matched, in the order given. */
  List<String> unmatched() {
    return scope.names().stream().filter(name -> !matched.contains(name)).toList();
  }

  /** What the agent says of a name that matched nothing. */
  static String said(String name) {
    return "proptastic agent: no class that loaded matched "
        + name
        + ", so nothing was rewritten there; a package ends in /, as com/example/";
  }
}
