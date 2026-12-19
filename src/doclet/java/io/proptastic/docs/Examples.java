package io.proptastic.docs;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.DocTrees;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePathScanner;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.tools.ToolProvider;

/// The API reference's examples, held to a run as the site's code is (the contract's D9, decision
/// 186): each fenced ` ```java ` block in a doc comment becomes a test, which the docs' source set
/// compiles and `docsTest` runs. The tests are written from the comments on every build and never
/// by hand, so an example can't drift from what runs.
///
/// An example is the body of a test, statements as a test would write them, with the words of
/// `Proptastic` and `Bounds`, JUnit's assertions and the common packages imported. What it declares
/// at its left edge with an annotation or a modifier, or a method, becomes a member of the
/// example's class, so a `@StepBuilder` interface reaches the annotation processor, a `static
/// class` with a `main` can run as a process of its own, and a `@Test` method runs as a test of its
/// own; a plain `class` or `record` is local to the test, as a reader would write it there. A block
/// fenced in anything but `java` isn't run: output, or a sketch of an argument.
///
/// Each word of the vocabulary, in the contract's `words`, has an example in the comment of a
/// declaration that spells it: one written in Markdown, `///`, until every comment is.
///
/// Run as `Examples <out> <contract.json> <directory>...`: every `.java` file under each directory
/// is parsed, never compiled, and each file with examples is written to `out` as a test class.
public final class Examples {
  private Examples() {}

  /// A word of the contract's `words`: `"word": "forAll"`.
  private static final Pattern WORD = Pattern.compile("\"word\": \"(?<word>\\w+)\"");

  /// A fenced block in a doc comment, its info string and its lines.
  private static final Pattern FENCE =
      Pattern.compile(
          "^(?<fence>```+)(?<info>[^\\n`]*)\\n(?<code>.*?)^\\k<fence>\\s*$",
          Pattern.MULTILINE | Pattern.DOTALL);

  /// A line at the example's left edge that starts a member rather than a statement: an annotation,
  /// a type with a modifier, `static class LeapYear {`, or a method, `static List<Integer>
  /// sort(List<Integer> xs) {`.
  private static final Pattern MEMBER =
      Pattern.compile(
          "^(?=\\S)(?:@\\w+.*"
              + "|(?:(?:public|static|final|sealed|abstract|private)\\s+)+"
              + "(?:record|interface|enum|class)\\s.*"
              + "|(?:(?:public|static|final|private|synchronized)\\s+)*"
              + "[\\w<>\\[\\],.? ]+\\s\\w+\\(.*\\)\\s*(?:throws [\\w., ]+)?\\{)$");

  public static void main(String[] args) throws IOException {
    var out = Path.of(args[0]);
    var words = words(Files.readString(Path.of(args[1])));
    var found = new ArrayList<Commented>();
    for (String directory : List.of(args).subList(2, args.length)) {
      for (Path file : javaFiles(Path.of(directory))) {
        found.addAll(commented(file));
      }
    }
    refuse(
        "each word of the vocabulary has an example in a doc comment of a declaration that"
            + " spells it (the contract's D9), and these have none: ",
        lacking(words, found));
    refuse(
        "an example's lines fit the source's "
            + WIDTH
            + " columns, as google-java-format would break them, and these don't: ",
        tooWide(found));
    write(out, found);
  }

  private static void refuse(String why, List<String> found) {
    if (!found.isEmpty()) {
      throw new IllegalStateException(why + String.join(", ", found));
    }
  }

  /// The widest a line of an example may be, its comment's `///` and indent included: the source's,
  /// which google-java-format holds the code to but leaves an example's code alone.
  static final int WIDTH = 100;

  /// Each example line wider than [#WIDTH], as `File.java:line`.
  static List<String> tooWide(List<Commented> found) throws IOException {
    var wide = new ArrayList<String>();
    for (Commented comment : found) {
      for (Example example : comment.examples()) {
        var lines = Files.readAllLines(comment.file());
        long last = example.line() + example.code().lines().count();
        for (long at = example.line(); at < last; at++) {
          if (lines.get((int) at - 1).length() > WIDTH) {
            wide.add(comment.file().getFileName() + ":" + at);
          }
        }
      }
    }
    return wide;
  }

  /// A declaration's doc comment: its file, its name, the line it starts on, whether it's Markdown,
  /// and its text.
  record Commented(Path file, String name, long line, boolean markdown, String text) {
    /// The comment's runnable examples, each with the line its code starts on: none in a
    /// traditional comment, where a fence is only text.
    List<Example> examples() {
      var examples = new ArrayList<Example>();
      if (!markdown) {
        return examples;
      }
      var fences = FENCE.matcher(text);
      while (fences.find()) {
        if (fences.group("info").strip().equals("java")) {
          var before = text.substring(0, fences.start("code"));
          long at = line + before.lines().count();
          examples.add(new Example(this, at, fences.group("code").stripIndent()));
        }
      }
      return examples;
    }
  }

  /// A block of Java in a doc comment, from `comment`, its code starting on `line`.
  record Example(Commented comment, long line, String code) {}

  static Set<String> words(String contract) {
    var section = contract.substring(contract.indexOf("\"words\": ["));
    section = section.substring(0, section.indexOf("\n  ],"));
    var words = new LinkedHashSet<String>();
    WORD.matcher(section).results().forEach(word -> words.add(word.group("word")));
    return words;
  }

  /// The words with no example in a doc comment of a declaration that spells them.
  static List<String> lacking(Set<String> words, List<Commented> found) {
    var shown = new HashSet<String>();
    found.stream()
        .filter(each -> !each.examples().isEmpty())
        .forEach(each -> shown.add(each.name()));
    return words.stream().filter(word -> !shown.contains(word)).toList();
  }

  private static List<Path> javaFiles(Path directory) throws IOException {
    try (Stream<Path> walk = Files.walk(directory)) {
      return walk.filter(path -> path.toString().endsWith(".java")).sorted().toList();
    }
  }

  /// Each declaration in `file` with a doc comment.
  static List<Commented> commented(Path file) throws IOException {
    var javac = ToolProvider.getSystemJavaCompiler();
    var files = javac.getStandardFileManager(null, Locale.ROOT, null);
    var task =
        (JavacTask)
            javac.getTask(
                null, files, null, List.of("-proc:none"), null, files.getJavaFileObjects(file));
    var trees = DocTrees.instance(task);
    var lines = Files.readAllLines(file);
    var found = new ArrayList<Commented>();
    for (CompilationUnitTree unit : task.parse()) {
      new Declarations(trees, unit, file, lines, found).scan(unit, null);
    }
    return found;
  }

  /// Walks one file's declarations, noting each with a doc comment.
  private static final class Declarations extends TreePathScanner<Void, Void> {
    private final DocTrees trees;
    private final CompilationUnitTree unit;
    private final Path file;
    private final List<String> lines;
    private final List<Commented> found;

    Declarations(
        DocTrees trees,
        CompilationUnitTree unit,
        Path file,
        List<String> lines,
        List<Commented> found) {
      this.trees = trees;
      this.unit = unit;
      this.file = file;
      this.lines = lines;
      this.found = found;
    }

    @Override
    public Void visitClass(ClassTree type, Void unused) {
      note(type.getSimpleName());
      return super.visitClass(type, null);
    }

    @Override
    public Void visitMethod(MethodTree method, Void unused) {
      note(method.getName());
      return null;
    }

    @Override
    public Void visitVariable(VariableTree field, Void unused) {
      note(field.getName());
      return null;
    }

    private void note(CharSequence name) {
      var text = trees.getDocComment(getCurrentPath());
      var comment = trees.getDocCommentTree(getCurrentPath());
      if (text != null && comment != null) {
        var at = trees.getSourcePositions().getStartPosition(unit, comment, comment);
        long line = unit.getLineMap().getLineNumber(at);
        boolean markdown = lines.get((int) line - 1).strip().startsWith("///");
        found.add(new Commented(file, name.toString(), line, markdown, text));
      }
    }
  }

  private static void write(Path out, List<Commented> found) throws IOException {
    var byFile = new LinkedHashMap<Path, List<Example>>();
    for (Commented comment : found) {
      for (Example example : comment.examples()) {
        byFile.computeIfAbsent(comment.file(), file -> new ArrayList<>()).add(example);
      }
    }
    var directory = out.resolve("docexamples");
    Files.createDirectories(directory);
    var written = new LinkedHashSet<String>();
    for (Map.Entry<Path, List<Example>> file : byFile.entrySet()) {
      var name = ExampleClass.name(file.getKey());
      if (!written.add(name)) {
        throw new IllegalStateException("two files' examples would both be " + name);
      }
      var source = ExampleClass.source(name, file.getKey(), file.getValue());
      try {
        Files.writeString(directory.resolve(name + ".java"), source);
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }
  }

  /// The test class of one file's examples.
  static final class ExampleClass {
    private ExampleClass() {}

    private static final String IMPORTS =
        """
        import static io.proptastic.Proptastic.*;
        import static io.proptastic.bounds.Bounds.*;
        import static io.proptastic.internet.Internet.*;
        import static org.junit.jupiter.api.Assertions.*;

        import io.proptastic.*;
        import io.proptastic.bounds.*;
        import io.proptastic.paths.*;
        import io.proptastic.serials.*;
        import java.math.*;
        import java.net.*;
        import java.time.*;
        import java.util.*;
        import java.util.concurrent.locks.*;
        import java.util.function.*;
        import org.junit.jupiter.api.DisplayName;
        import org.junit.jupiter.api.Nested;
        import org.junit.jupiter.api.Test;
        """;

    /// `Proptastic.java` → `ProptasticExamples`.
    static String name(Path file) {
      return file.getFileName().toString().replaceFirst("\\.java$", "") + "Examples";
    }

    static String source(String name, Path file, List<Example> examples) {
      var shown = file.getFileName().toString();
      var source = new StringBuilder();
      source.append("package docexamples;\n\n").append(IMPORTS).append('\n');
      source.append("/** The examples in ").append(shown).append("'s doc comments, as run. */\n");
      source.append("@DisplayName(\"").append(shown).append("'s examples\")\n");
      source.append("class ").append(name).append(" {\n");
      examples.forEach(example -> source.append(nested(shown, example)));
      return source.append("}\n").toString();
    }

    /// One example's class, `{…}` filled in: its members, then its statements as a test.
    private static final String NESTED =
        """

          /** {shown}:{line}, on {name}. */
          @Nested
          @DisplayName("{name}, line {line}")
          class Line{line} {
        {members}    @Test
            void runs() throws Exception {
        {statements}    }
          }
        """;

    /// One example as a nested class: its members, then its statements as a test.
    private static String nested(String shown, Example example) {
      var members = new StringBuilder();
      var statements = new StringBuilder();
      split(example.code(), members, statements);
      return NESTED
          .replace("{shown}", shown)
          .replace("{line}", Long.toString(example.line()))
          .replace("{name}", example.comment().name())
          .replace("{members}", members.toString().indent(4))
          .replace("{statements}", statements.toString().indent(6));
    }

    /// `code`'s members, each from a line [#MEMBER] matches to the line its braces close on, into
    /// `members`; the rest, the test's statements, into `statements`.
    private static void split(String code, StringBuilder members, StringBuilder statements) {
      int depth = -1; // in a member while 0 or more
      for (String line : code.lines().toList()) {
        if (depth < 0 && MEMBER.matcher(line).matches()) {
          depth = 0;
        }
        (depth < 0 ? statements : members).append(line).append('\n');
        if (depth >= 0) {
          depth += count(line, '{') - count(line, '}');
          depth = depth == 0 && (line.contains("}") || line.endsWith(";")) ? -1 : depth;
        }
      }
    }

    private static int count(String line, char wanted) {
      return (int) line.chars().filter(each -> each == wanted).count();
    }
  }
}
