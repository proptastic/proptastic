package io.proptastic.core;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The docs' guides that what proptastic prints points to, each once a run, so a line a reader
 * doesn't follow says where it's explained without saying it under every property. A run is the
 * process the tests run in.
 */
public final class Guides {
  private Guides() {}

  /**
   * Where the docs' pages are read until the site has an address of its own: the pages' source on
   * GitHub, which renders each one. When the site has a domain, this is it.
   */
  static final String DOCS =
      "https://github.com/proptastic/proptastic/blob/main/docs/src/content/docs/";

  /** "How sure is a pass?", which the {@code how sure:} line points to. */
  public static final String HOW_SURE = DOCS + "concepts/how-sure-is-a-pass.mdx";

  /** The guides this run has pointed to already. */
  private static final Set<String> POINTED = ConcurrentHashMap.newKeySet();

  /**
   * {@code why: <guide>}, right-aligned under a {@code how sure:} line, the first time this run
   * asks for the guide; empty after that.
   */
  public static Optional<String> once(String guide) {
    return POINTED.add(guide) ? Optional.of("       why: " + guide) : Optional.empty();
  }

  /**
   * Forgets what this run pointed to, so the next line points again, as a run's first does: for a
   * test that shows what one property prints when it runs alone.
   */
  public static void newRun() {
    POINTED.clear();
  }

  /**
   * Whether {@code PROPTASTIC_EXPLAIN} asks for the long form under each {@code how sure:} line.
   */
  public static boolean explain() {
    return explain(System.getenv());
  }

  /** {@link #explain()}, with {@code environment} in place of the process's. */
  static boolean explain(Map<String, String> environment) {
    var said = Setting.EXPLAIN.value(environment);
    return said != null
        && (said.equals("1") || said.equalsIgnoreCase("true") || said.equalsIgnoreCase("on"));
  }
}
