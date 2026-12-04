package io.proptastic.commands;

import java.nio.file.Path;

/**
 * proptastic-rs's own fixtures, copied from its {@code crates/proptastic-files/tests/fixtures}: the
 * files the Java library left after real runs, which the CLI's tests read, so the Java port reads
 * the same recordings. {@code java/} is the library's run of {@code SortProperties} at proptastic
 * 292e4a4: its proptastic directory, {@code build/proptastic} there, is {@code java/proptastic}
 * here, and its {@code .proptastic/corpus} is {@code java/corpus}, as git here ignores both names.
 * {@code cli/} is the CLI's own: its docs pages, whose outputs were captured from real runs, and
 * the files those runs left, from {@code crates/proptastic-cli/tests/fixtures} ({@code cli/magic}
 * is a real coverage-guided search's, {@code docs/fuzz.md}'s).
 */
final class Fixtures {
  private Fixtures() {}

  static Path dir(String name) {
    return Path.of(System.getProperty("fixtures")).resolve(name);
  }
}
