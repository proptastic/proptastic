package docs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The docs show the code the build runs, and the failures it prints. Each page under
 * docs/src/content/docs marks a code block with an MDX comment just above it. {@code snippet: name}
 * is the code between {@code // snippet: name} and {@code // end snippet} in src/docs/java, or
 * several names, joined by a blank line. {@code output: class#method} is a failure: the method runs
 * with the seed the block's header shows, and must print the block exactly. {@code passes:
 * class#method} is what a property prints when it passes, the line saying what it checked: the
 * method runs with seed {@code 0x5eed} and must pass, printing the block exactly. When a change
 * moves any of them, run the property and paste what it prints.
 *
 * <p>sample-frameworks holds a build for each test framework, which only its own build tool can
 * run. Its snippets are marked the same way, with {@code <!-- snippet: name -->} in a pom, and the
 * walkthrough's TLA+ spec and Lean model with {@code \* snippet: name} and {@code -- snippet:
 * name}. {@code capture: path} is a file, named from the repository's root, that a real run wrote:
 * scripts/frameworks.sh, such as {@code sample-frameworks/junit5/gradle.txt}, or TLC, such as
 * {@code src/docs/tla/designs/lock.txt}. The block must be the file.
 */
class DocsTest {
  private static final Pattern BLOCK =
      Pattern.compile(
          "\\{/\\* (?<kind>snippet|output|passes|capture): (?<names>[^*]+?) \\*/}\\n"
              + "```(?<language>\\w*)[^\\n]*\\n(?<body>.*?)```",
          Pattern.DOTALL);

  private static final Pattern REGION =
      Pattern.compile(
          "^[ \\t]*(?<marker>//|<!--|--|\\\\\\*) snippet: (?<name>\\S+)(?: -->)?\\n(?<body>.*?)"
              + "^[ \\t]*\\k<marker> end snippet(?: -->)?$",
          Pattern.MULTILINE | Pattern.DOTALL);

  /** The directories a build writes, whose files are no page's source. */
  private static final Set<String> BUILT = Set.of("build", "target", ".gradle", ".kotlin", ".lake");

  /** The seed a pass shown on a page runs with, so its counts are the same run after run. */
  private static final String PASSES_WITH = "0x5eed";

  private static final Pattern SEED = Pattern.compile("\\(seed (?<seed>0x[0-9a-f]+)\\)");

  @TempDir Path dir;

  @BeforeEach
  void quietly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.CORPUS, "off");
    System.setProperty(Settings.DIR, dir.toString());
  }

  @AfterEach
  void asBefore() {
    for (var key : List.of(Settings.REPLAY, Settings.CORPUS, Settings.DIR, Settings.SEED)) {
      System.clearProperty(key);
    }
  }

  @Test
  void everyCodeBlockIsCodeTheBuildRuns() throws IOException {
    var regions = regions();
    var blocks = blocks("snippet");
    assertFalse(blocks.isEmpty(), "no page marks a snippet");
    for (var block : blocks) {
      var names = List.of(block.names().split(",\\s*"));
      var code =
          names.stream()
              .map(name -> Objects.requireNonNull(regions.get(name), "no snippet " + name))
              .collect(Collectors.joining("\n"));
      assertEquals(code, block.body(), "the page's block " + names);
    }
  }

  @Test
  void everyFailureShownIsWhatTheBuildPrints() throws IOException, ReflectiveOperationException {
    var blocks = blocks("output");
    assertFalse(blocks.isEmpty(), "no page marks an output");
    for (var block : blocks) {
      var shown = block.body().stripTrailing();
      var seed = SEED.matcher(shown);
      assertTrue(seed.find(), "no seed in the header of " + block.names());
      System.setProperty(Settings.SEED, seed.group("seed"));
      assertEquals(shown, printed(block.names()), "the page's failure");
    }
  }

  @Test
  void everyPassShownIsWhatTheBuildPrints() throws IOException, ReflectiveOperationException {
    var blocks = blocks("passes");
    assertFalse(blocks.isEmpty(), "no page marks a pass");
    System.setProperty(Settings.SEED, PASSES_WITH);
    for (var block : blocks) {
      assertEquals(block.body().stripTrailing(), passed(block.names()), "the page's pass");
    }
  }

  @Test
  void everyCaptureShownIsWhatARunPrinted() throws IOException {
    var blocks = blocks("capture");
    assertFalse(blocks.isEmpty(), "no page marks a capture");
    for (var block : blocks) {
      var file = setting("docs.root").resolve(block.names());
      assertEquals(Files.readString(file), block.body(), "the page's capture of " + block.names());
    }
  }

  /** What the property {@code class#method} prints when it fails. */
  private static String printed(String property) throws ReflectiveOperationException {
    var test = instance(property);
    var thrown =
        assertThrows(InvocationTargetException.class, () -> test.method().invoke(test.instance()));
    var failure = assertInstanceOf(PropertyFailure.class, thrown.getCause());
    // These run under this build's docsTest task, and a rerun line names the task that ran it; a
    // reader's own runs under test, as the page shows.
    return Objects.requireNonNull(failure.getMessage())
        .replace(" ./gradlew docsTest --tests ", " ./gradlew test --tests ");
  }

  /** What the property {@code class#method} prints when it passes. */
  private static String passed(String property) throws ReflectiveOperationException {
    var test = instance(property);
    var printed = new ByteArrayOutputStream();
    var out = System.out;
    System.setOut(new PrintStream(printed, true, StandardCharsets.UTF_8));
    try {
      test.method().invoke(test.instance());
    } finally {
      System.setOut(out);
    }
    return printed.toString(StandardCharsets.UTF_8).stripTrailing();
  }

  /** A test class's method, and an instance of the class to call it on. */
  private record Instance(Object instance, Method method) {}

  private static Instance instance(String property) throws ReflectiveOperationException {
    var parts = property.split("#", 2);
    var type = Class.forName(parts[0]);
    var method = type.getDeclaredMethod(parts[1]);
    var constructor = type.getDeclaredConstructor();
    constructor.setAccessible(true);
    method.setAccessible(true);
    return new Instance(constructor.newInstance(), method);
  }

  /** A marked block on a page: its kind, the names after the kind, and the text inside. */
  private record Block(String kind, String names, String body) {}

  /** Every page's blocks of the kind given, in order. */
  private static List<Block> blocks(String kind) throws IOException {
    var found = new ArrayList<Block>();
    for (var page : files(setting("docs.dir"), ".mdx")) {
      var block = BLOCK.matcher(Files.readString(page));
      while (block.find()) {
        if (block.group("kind").equals(kind)) {
          found.add(new Block(kind, block.group("names"), block.group("body")));
        }
      }
    }
    return found;
  }

  /**
   * Each snippet in src/docs/java, sample-frameworks and the walkthrough's TLA+ spec and Lean model
   * by name, its lines moved left as far as they all go.
   */
  private static Map<String, String> regions() throws IOException {
    var sources = new ArrayList<>(files(setting("docs.source"), ".java"));
    for (var extension : List.of(".java", ".kt", ".kts", ".groovy", ".xml")) {
      sources.addAll(files(setting("docs.samples"), extension));
    }
    for (var extension : List.of(".tla", ".cfg", ".lean")) {
      sources.addAll(files(setting("docs.models"), extension));
    }
    var regions = new HashMap<String, String>();
    for (var source : sources) {
      var region = REGION.matcher(Files.readString(source));
      while (region.find()) {
        var name = region.group("name");
        var previous = regions.put(name, region.group("body").stripTrailing().stripIndent() + "\n");
        assertEquals(null, previous, "two snippets named " + name);
      }
    }
    return regions;
  }

  /** The files under {@code root} with the extension, but none a build wrote. */
  private static List<Path> files(Path root, String extension) throws IOException {
    try (Stream<Path> paths = Files.walk(root)) {
      return paths
          .filter(path -> path.toString().endsWith(extension))
          .filter(path -> !built(root.relativize(path)))
          .sorted()
          .toList();
    }
  }

  private static boolean built(Path path) {
    for (var part : path) {
      if (BUILT.contains(part.toString())) {
        return true;
      }
    }
    return false;
  }

  private static Path setting(String key) {
    return Path.of(Objects.requireNonNull(System.getProperty(key), key + " isn't set"));
  }
}
