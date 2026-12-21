package io.proptastic.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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
  void aChainSplitOverTwoLinesIsReadFromItsFirst() {
    assertEquals(
        Optional.of("var first = prices.get(0).orElseThrow()"),
        at(2, "var first = prices.get(0)", "    .orElseThrow();"));
  }

  @Test
  void aChainWithATypeArgumentIsReadWhole() {
    assertEquals(
        Optional.of("var none = Collections.<Integer>emptyList().get(0)"),
        at(3, "var none = Collections", "    .<Integer>emptyList()", "    .get(0);"));
  }

  @Test
  void aLambdaClosedInAChainsLineIsPartOfTheChain() {
    assertEquals(
        Optional.of("var total = Optional.of(price).map(cents -> cents + fee).orElseThrow()"),
        at(
            3,
            "var total = Optional.of(price)",
            "    .map(cents -> cents + fee)",
            "    .orElseThrow();"));
    // a lambda still open at its line's end is where the chain starts, the check's or another's
    assertEquals(
        Optional.of("f(ys.map(y -> y + 1)).isTrue()"),
        at(2, ".check(xs -> f(ys.map(y -> y + 1))", "    .isTrue());"));
  }

  @Test
  void aChainWithALambdaFailingAtItsEndShowsTheWholeChain() {
    var failed = assertThrows(NoSuchElementException.class, SourceLineTest::firstDoubledPositive);
    var line = failed.getStackTrace()[lineIn(failed)].getLineNumber();
    assertEquals(
        Optional.of(
            "↳ return List.of(-1, -2, -3).stream().filter(number -> number > 0)"
                + ".map(number -> number * 2).findFirst().orElseThrow()   SourceLineTest.java:"
                + line),
        SourceLine.of(failed, SourceLineTest.class, 200));
  }

  private static int firstDoubledPositive() {
    return List.of(-1, -2, -3).stream()
        .filter(number -> number > 0)
        .map(number -> number * 2)
        .findFirst()
        .orElseThrow();
  }

  @Test
  void aChainIsReadAcrossItsLinesUpToTheMost() {
    assertEquals(Optional.of(".a.b"), at(2, ".a", ".b"));
    assertEquals(Optional.of("assertThat(x).isTrue()"), at(1, "assertThat(x)", "    .isTrue();"));
    // Kotlin's safe call carries a chain on too
    assertEquals(Optional.of("assertThat(x)?.isTrue()"), at(2, "assertThat(x)", "    ?.isTrue()"));
    var chain = Collections.nCopies(Statement.MOST + 1, ".b");
    assertEquals(Optional.of(".b".repeat(Statement.MOST)), Statement.at(chain, chain.size()));
  }

  @Test
  void aLambdasLineIsReadFromItsArrowOnlyForALambdasFrame() {
    var line = List.of("assertThrows(E.class, () -> f(x));");
    assertEquals(Optional.of("assertThrows(E.class, () -> f(x))"), Statement.at(line, 1, false));
    assertEquals(Optional.of("f(x)"), Statement.at(line, 1, true));
    assertEquals(Optional.of("f(x)"), Statement.at(List.of("-> f(x)"), 1, true));
    // a chain above stops at an arrow, even one that starts its line
    assertEquals(
        Optional.of("assertThat(xs).isEmpty()"),
        at(3, "foo", "-> assertThat(xs)", "    .isEmpty();"));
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
    // a blank line adds nothing, and a closing bracket meets what it closes
    assertEquals(
        Optional.of("assertEquals(2, x)"), at(1, "assertEquals(", "  2,", "", "  x", ");"));
    assertEquals(Optional.of("f(xs[0])"), at(1, "f(xs[", "  0", "])"));
    // read from below a blank, a chain starts as it's written
    assertEquals(Optional.of(".isEmpty()"), at(1, "", "    .isEmpty()"));
    // only the brackets a statement closes at its end go
    assertEquals(Optional.of("assertTrue(ok)), b"), at(1, "assertTrue(ok)), b"));
  }

  @Test
  void aStatementOfTheMostLinesIsReadWhole() {
    var most = new java.util.ArrayList<>(List.of("x", "f("));
    most.addAll(Collections.nCopies(Statement.MOST - 2, "  x,"));
    most.add(")");
    assertEquals(Optional.of("f(x, x, x, x, x, x,)"), Statement.at(most, 2));
    most.add(2, "  x,");
    assertEquals(Optional.of("f(x, x, x, x, x, x, x, …"), Statement.at(most, 2));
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
    assertEquals("a / b /", Statement.code("a / b /"));
  }

  @Test
  void aQuoteIsReadToItsEnd() {
    // an escaped quote doesn't end a string, nor a character literal
    assertEquals(0, Statement.depth("f(\"\\\"(\")"));
    assertEquals(0, Statement.depth("f('\\\"', \"(\")"));
    assertEquals(0, Statement.depth("f('(', ')')"));
    // nor is a string left open closed, or a lone quote one
    assertEquals(1, Statement.depth("f(\"open"));
    assertEquals(2, Statement.depth("f('("));
    // Rust's lifetime is no quote
    assertEquals(0, Statement.depth("f(x: &'a str)"));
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
    assertEquals(
        "↳ assertTrue(ok)   SortTest.java:20",
        SourceLine.laidOut("assertTrue(ok)", "SortTest.java:20", 35));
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
    failed.setStackTrace(
        new StackTraceElement[] {
          new StackTraceElement(SourceLineTest.class.getName(), "keepsSize", null, 20),
        });
    assertEquals(Optional.empty(), SourceLine.of(failed, SourceLineTest.class, 100));
    failed.setStackTrace(
        new StackTraceElement[] {
          new StackTraceElement(
              SourceLineTest.class.getName(), "keepsSize", "SourceLineTest.java", 0),
        });
    assertEquals(Optional.empty(), SourceLine.of(failed, SourceLineTest.class, 100));
  }

  @Test
  void aMethodsLineIsReadWholeThoughItHasAnArrow() {
    var failed = assertThrows(AssertionFailedError.class, SourceLineTest::countsPositives);
    var line = failed.getStackTrace()[lineIn(failed)].getLineNumber();
    assertEquals(
        Optional.of(
            "↳ assertEquals(2, List.of(1).stream().filter(number -> number > 0).count())   SourceLineTest.java:"
                + line),
        SourceLine.of(failed, SourceLineTest.class, 200));
  }

  private static void countsPositives() {
    assertEquals(2, List.of(1).stream().filter(number -> number > 0).count());
  }

  @Test
  void aNestedClassesFailureIsReadFromItsOutermostClasssSource() {
    var failed = assertThrows(AssertionFailedError.class, () -> assertEquals(2, List.of(1).size()));
    var line = failed.getStackTrace()[lineIn(failed)].getLineNumber();
    assertEquals(
        Optional.of("↳ assertEquals(2, List.of(1).size())   SourceLineTest.java:" + line),
        SourceLine.of(failed, Missing.class, 100));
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
    assertEquals(Optional.empty(), SourceLine.loadedFrom(String.class));
    assertEquals("test", SourceLine.ownSet(SourceLine.loadedFrom(String.class)));
    // Gradle's build/classes/java/<set>, a folder
    var classes = SourceLine.loadedFrom(SourceLineTest.class).orElseThrow();
    assertTrue(Files.isDirectory(classes), classes.toString());
    assertEquals("integ", SourceLine.ownSet(Optional.of(Path.of("build/classes/java/integ"))));
  }

  @Test
  void theProjectsAreTheWorkingFolderThenThoseAboveTheClassesWithASrc(@TempDir Path folder)
      throws IOException {
    var work = folder.resolve("work");
    var project = Files.createDirectories(folder.resolve("project/src")).getParent();
    Files.createDirectories(project.resolve("a/b/c/d/e/f"));
    // five up from the classes is looked in, six isn't
    assertEquals(
        List.of(work, project),
        SourceLine.projects(work, Optional.of(project.resolve("a/b/c/d/e"))));
    assertEquals(
        List.of(work), SourceLine.projects(work, Optional.of(project.resolve("a/b/c/d/e/f"))));
    // nor is the working folder twice, nor above a relative folder's top
    assertEquals(List.of(project), SourceLine.projects(project, Optional.of(project.resolve("a"))));
    assertEquals(List.of(work), SourceLine.projects(work, Optional.of(Path.of("build"))));
    assertEquals(List.of(work), SourceLine.projects(work, Optional.empty()));
  }

  @Test
  void theRootsAreTheTestsSetsFirstThenTheOthersByName(@TempDir Path folder) throws IOException {
    var project = folder.resolve("project");
    for (var root : List.of("main/java", "test/kotlin", "test/java", "integ/groovy", "docs/a")) {
      Files.createDirectories(project.resolve("src").resolve(root));
    }
    Files.writeString(project.resolve("src/test/scala"), "a file, not a folder");
    var other = folder.resolve("other");
    Files.createDirectories(other.resolve("src/main/scala"));
    var src = project.resolve("src");
    assertEquals(
        List.of(
            src.resolve("test/java"),
            src.resolve("test/kotlin"),
            src.resolve("integ/groovy"),
            src.resolve("main/java"),
            other.resolve("src/main/scala")),
        SourceLine.roots(List.of(folder, project, other), "test"));
    assertEquals(
        List.of(
            src.resolve("main/java"),
            src.resolve("integ/groovy"),
            src.resolve("test/java"),
            src.resolve("test/kotlin")),
        SourceLine.roots(List.of(project), "main"));
  }

  @Test
  void theSourceIsTheFirstRootsFileInThePackagesFolder(@TempDir Path folder) throws IOException {
    var first = folder.resolve("first");
    var second = folder.resolve("second");
    var roots = List.of(first, second);
    write(second.resolve("com/example/SortTest.java"), "second");
    assertEquals(
        Optional.of(List.of("second")),
        SourceLine.source("com.example.SortTest", "SortTest.java", roots));
    write(first.resolve("com/example/SortTest.java"), "first");
    assertEquals(
        Optional.of(List.of("first")),
        SourceLine.source("com.example.SortTest", "SortTest.java", roots));
    // a class in no package, and a folder of the file's name
    write(second.resolve("SortTest.java"), "unnamed");
    Files.createDirectories(first.resolve("SortTest.java"));
    assertEquals(
        Optional.of(List.of("unnamed")), SourceLine.source("SortTest", "SortTest.java", roots));
    assertEquals(Optional.empty(), SourceLine.source("SortTest", "Other.java", roots));
    assertEquals(Optional.empty(), SourceLine.source("SortTest", "SortTest.java", List.of()));
    // a file that isn't UTF-8 has no lines
    Files.write(first.resolve("Latin.java"), new byte[] {(byte) 0xe9});
    write(second.resolve("Latin.java"), "second");
    assertEquals(Optional.empty(), SourceLine.source("Latin", "Latin.java", roots));
  }

  private static void write(Path file, String text) throws IOException {
    Files.createDirectories(file.getParent());
    Files.writeString(file, text);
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
