package io.proptastic.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;
import tools.jackson.databind.json.JsonMapper;

/** The line of the test a failure came from (decision 191), read from the test's source. */
class SourceLineTest {
  private static Optional<String> at(int line, String... lines) {
    return Statement.at(List.of(lines), line);
  }

  @Test
  void anAssertionOnItsOwnLineIsThatLineWithoutItsSemicolon() {
    assertEquals(
        Optional.of("assertThat(sorted).hasSameSizeAs(xs)"),
        at(2, "var sorted = sort(xs);", "    assertThat(sorted).hasSameSizeAs(xs);", "});"));
  }

  @Test
  void anAssertionInsideTheCheckIsReadFromAfterItsArrow() {
    assertEquals(
        Optional.of("assertEquals(2, xs.size())"),
        at(1, "    .check(xs -> assertEquals(2, xs.size()));"));
    assertEquals(
        Optional.of("assertThat(xs).isEmpty()"),
        at(1, "forAll(lists(integers())).check((xs, ys) -> assertThat(xs).isEmpty());"));
    // Kotlin's and Groovy's closures, with their parameter or with it
    assertEquals(
        Optional.of("assertThat(xs).isEmpty()"),
        at(1, ".check { xs -> assertThat(xs).isEmpty() }"));
    assertEquals(
        Optional.of("assertThat(it).isEmpty()"), at(1, ".check { assertThat(it).isEmpty() }"));
  }

  @Test
  void aChainJavacRecordsOnItsLastLineIsReadFromItsFirst() {
    assertEquals(
        Optional.of("assertThat(sorted).hasSize(2).hasSameSizeAs(xs)"),
        at(3, "  assertThat(sorted)", "      .hasSize(2)", "      .hasSameSizeAs(xs);"));
    // up to a lambda's arrow on the line above
    assertEquals(
        Optional.of("assertThat(sort(xs)).hasSameSizeAs(xs)"),
        at(2, "    .check(xs -> assertThat(sort(xs))", "        .hasSameSizeAs(xs));"));
  }

  @Test
  void aStatementOverLinesIsJoinedUntilItsBracketsClose() {
    assertEquals(
        Optional.of("assertEquals(2, sort(xs).size(), \"keeps size\")"),
        at(
            1,
            "    assertEquals(",
            "        2, // two in",
            "        sort(xs).size(),",
            "        \"keeps size\");",
            "    next();"));
  }

  @Test
  void aStatementLongerThanTheMostEndsInAnEllipsis() {
    var lines = new java.util.ArrayList<String>();
    lines.add("assertThat(List.of(");
    lines.addAll(Collections.nCopies(Statement.MOST + 2, "    1,"));
    lines.add("));");
    var said = Statement.at(lines, 1).orElseThrow();
    assertThat(said).startsWith("assertThat(List.of(1, 1,").endsWith(" …");
  }

  @Test
  void bracketsInStringsCharactersAndCommentsCloseNothing() {
    assertEquals(0, Statement.depth("assertEquals(\")\", s, ')');"));
    assertEquals(0, Statement.depth("f('\\'', '(')"));
    assertEquals("a(b) ", Statement.code("a(b) // c(d"));
    assertEquals("a(\"// not\")", Statement.code("a(\"// not\")"));
  }

  @Test
  void aBlankOrMissingLineHasNone() {
    assertEquals(Optional.empty(), at(2, "x", "   "));
    assertEquals(Optional.empty(), at(3, "x"));
    assertEquals(Optional.empty(), at(0, "x"));
  }

  @Test
  void theLineFitsTheWidthAndKeepsItsPlace() {
    assertEquals(
        "↳ assertTrue(ok)   SortTest.java:20",
        SourceLine.laidOut("assertTrue(ok)", "SortTest.java:20", 100));
    var cut =
        SourceLine.laidOut(
            "assertEquals(aRatherLongName(xs), anotherLongName(ys))", "SortTest.java:20", 48);
    assertEquals("↳ assertEquals(aRatherLongNa…   SortTest.java:20", cut);
    assertEquals(48, cut.codePointCount(0, cut.length()));
  }

  @Test
  void anAssertJFailureShowsItsLine() {
    var failed =
        assertThrows(
            AssertionError.class, () -> assertThat(List.of(1)).hasSameSizeAs(List.of(1, 2)));
    var line = failed.getStackTrace()[lineIn(failed)].getLineNumber();
    assertEquals(
        Optional.of(
            "↳ assertThat(List.of(1)).hasSameSizeAs(List.of(1, 2))   SourceLineTest.java:" + line),
        SourceLine.of(failed, SourceLineTest.class, 100));
  }

  @Test
  void theLineHasTheContractsShape() throws IOException {
    var contract =
        JsonMapper.builder().build().readTree(Files.readString(Path.of("contract/v1.json")));
    var shape = contract.get("output").get("sourceLine").get("pattern").asString();
    for (var line :
        List.of(
            SourceLine.laidOut("assertTrue(ok)", "SortTest.java:20", 100),
            SourceLine.laidOut("assertEquals(aRatherLongName(xs), b)", "SortTest.kt:7", 40),
            SourceLine.laidOut("x …", "SortSpec.groovy:12", 100))) {
      assertThat(line).matches(shape);
    }
  }

  @Test
  void aJUnitFailureShowsItsLine() {
    var failed = assertThrows(AssertionFailedError.class, () -> assertEquals(2, List.of(1).size()));
    var line = failed.getStackTrace()[lineIn(failed)].getLineNumber();
    assertEquals(
        Optional.of("↳ assertEquals(2, List.of(1).size())   SourceLineTest.java:" + line),
        SourceLine.of(failed, SourceLineTest.class, 100));
  }

  @Test
  void aFileThatCantBeFoundShowsNothing() {
    var failed = new AssertionError("expected: <2> but was: <1>");
    failed.setStackTrace(
        new StackTraceElement[] {
          new StackTraceElement("com.example.SortTest", "lambda$keepsSize$0", "SortTest.java", 20)
        });
    assertEquals(Optional.empty(), SourceLine.of(failed, Missing.class, 100));
    // nor does a frame with no line, as compiled without debug information
    failed.setStackTrace(
        new StackTraceElement[] {
          new StackTraceElement(SourceLineTest.class.getName(), "keepsSize", null, -1)
        });
    assertEquals(Optional.empty(), SourceLine.of(failed, SourceLineTest.class, 100));
  }

  @Test
  void proptasticsOwnFailuresSayWhatFailedThemselves() {
    // an exception of proptastic's, as an invariant's or a model's is
    assertEquals(Optional.empty(), SourceLine.of(new Ours(), SourceLineTest.class, 100));
    // thrown in proptastic's code, under the test's frame: a law's check
    var law = new AssertionError("transitive");
    law.setStackTrace(
        new StackTraceElement[] {
          new StackTraceElement("io.proptastic.Laws", "check", "Laws.java", 40),
          new StackTraceElement(SourceLineTest.class.getName(), "law", "SourceLineTest.java", 1)
        });
    assertEquals(Optional.empty(), SourceLine.of(law, SourceLineTest.class, 100));
  }

  @Test
  void theSourceSetIsTheClassesFoldersName() {
    assertEquals("test", SourceLine.setOf(Path.of("build/classes/java/test")));
    assertEquals("kotlinTest", SourceLine.setOf(Path.of("build/classes/kotlin/kotlinTest")));
    assertEquals("test", SourceLine.setOf(Path.of("target/test-classes")));
    assertEquals("main", SourceLine.setOf(Path.of("target/classes")));
  }

  @Test
  void aClassLoadedFromNoFolderIsATest() {
    // the JDK's own classes have no code source
    assertEquals("test", SourceLine.ownSet(String.class));
  }

  /** Where in {@code failed}'s stack this class's first frame is. */
  private static int lineIn(Throwable failed) {
    var frames = failed.getStackTrace();
    for (int at = 0; at < frames.length; at++) {
      if (frames[at].getClassName().startsWith(SourceLineTest.class.getName())) {
        return at;
      }
    }
    throw new AssertionError("no frame of this class", failed);
  }

  /** An exception of proptastic's own, by its package. */
  private static final class Ours extends AssertionError {
    private static final long serialVersionUID = 1L;
  }

  /** A test class whose source isn't anywhere. */
  private static final class Missing {}
}
