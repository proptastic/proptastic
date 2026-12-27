package docs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.Colour;
import io.proptastic.core.Guides;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Setting;
import io.proptastic.core.Settings;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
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
 * method runs with seed {@code 0x5eed} and must pass, printing the block exactly. {@code throws:
 * class#method} is a run that fails without a counterexample, its message. {@code warns:
 * class#method} is a health check's warning: the method runs with seed {@code 0x5eed} and must
 * pass, writing the block to stderr exactly, but for how many seconds drawing took, which no two
 * runs agree on, so the page keeps the figure from the run that wrote it. When a change moves any
 * of them, {@code just docs-output} prints them again: read the diff.
 *
 * <p>sample-frameworks holds a build for each test framework, which only its own build tool can
 * run. Its snippets are marked the same way, with {@code <!-- snippet: name -->} in a pom, and the
 * walkthrough's TLA+ spec and Lean model with {@code \* snippet: name} and {@code -- snippet:
 * name}. {@code capture: path} is a file, named from the repository's root, that a real run wrote:
 * scripts/frameworks.sh, such as {@code sample-frameworks/junit5/gradle.txt}, or TLC, such as
 * {@code models/tla/designs/lock.txt}. The block must be the file.
 */
class DocsTest {
  private static final Pattern BLOCK =
      Pattern.compile(
          "(?<open>\\{/\\*|<!--) (?<kind>snippet|output|passes|throws|warns|capture):"
              + " (?<names>[^*]+?) (?<close>\\*/}|-->)\\n"
              + "```(?<language>\\w*)[^\\n]*\\n(?<body>.*?)```",
          Pattern.DOTALL);

  private static final Pattern REGION =
      Pattern.compile(
          "^[ \\t]*(?<marker>//|<!--|--|\\\\\\*) snippet: (?<name>\\S+)(?: -->)?\\n(?<body>.*?)"
              + "^[ \\t]*\\k<marker> end snippet(?: -->)?$",
          Pattern.MULTILINE | Pattern.DOTALL);

  /** The directories a build writes, whose files are no page's source. */
  private static final Set<String> BUILT = Set.of("build", "target", ".gradle", ".kotlin", ".lake");

  /** What keeps a test meant to fail out of the build. A reader's copy doesn't want it. */
  private static final Pattern FAILING = Pattern.compile("(?m)^[ \\t]*@Tag\\(\"failing\"\\)\\n");

  /** The widest a snippet's line may be: what a page's code column shows without scrolling. */
  private static final int SNIPPET_WIDTH = 80;

  /** The width past which an output line is listed. */
  private static final int OUTPUT_WIDTH = 80;

  /** The seed a pass shown on a page runs with, so its counts are the same run after run. */
  private static final String PASSES_WITH = "0x5eed";

  /** How long a {@code slow} warning says drawing took, which differs from run to run. */
  private static final Pattern SECONDS =
      Pattern.compile(
          "(?<took> values took )[0-9][0-9,]*\\.[0-9](?<unit> s, not counting the checks)");

  private static final Pattern SEED = Pattern.compile("\\(seed (?<seed>0x[0-9a-f]+)\\)");

  /** The agent format's fence, its token random each run. */
  private static final Pattern AGENT_TOKEN =
      Pattern.compile("(?<end><<(?:end )?)proptastic-data [0-9a-f]{8}>>");

  /**
   * The version of the tz database a page shows in a failure's {@code tzdb} fact. Each JDK carries
   * its own copy, so the build's version stands in for it, as the agent format's token does.
   */
  private static final String PAGE_TZDB = "2026e";

  /** The {@code tzdb} fact's value, with any colour around it. */
  private static final Pattern TZDB =
      Pattern.compile(
          "(?<fact>tzdb:(?:\\e\\[[0-9;]*m)?\\s+(?:\\e\\[[0-9;]*m)?)(?<version>[0-9]{4}[a-z]+)");

  /** A pinned example's failure's header, which names no seed. */
  private static final Pattern EXAMPLE = Pattern.compile(" failed on example [0-9,]+ of [0-9,]+");

  /** What a coloured capture's name says in place of a seed, for a run with none. */
  private static final String NO_SEED = "example";

  /** A coloured capture's name: the property, then the seed it runs with. */
  private static final Pattern CAPTURE =
      Pattern.compile("(?<type>.+)\\.(?<method>[^.]+)\\.(?<seed>0x[0-9a-f]+|example)\\.ansi");

  /** A page's import of a coloured capture it shows itself. */
  private static final Pattern IMPORTED = Pattern.compile("data/colour/(?<name>[^'\"/]+\\.ansi)");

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

  /**
   * A snippet fits the page's code column without scrolling: 80 columns, as the page shows it,
   * moved left. The formatters wrap at 100 and don't read TLA+ or Lean, so this is the check.
   */
  @Test
  void everySnippetFitsThePage() throws IOException {
    var regions = sources();
    var wide = new ArrayList<String>();
    for (var block : blocks("snippet")) {
      for (var name : List.of(block.names().split(",\\s*"))) {
        var region = Objects.requireNonNull(regions.get(name), "no snippet " + name);
        var lines = region.body().lines().toList();
        for (int i = 0; i < lines.size(); i++) {
          if (lines.get(i).length() > SNIPPET_WIDTH) {
            wide.add(
                "%s shows %s:%d, %d columns"
                    .formatted(
                        block.page(), region.file(), region.line() + i, lines.get(i).length()));
          }
        }
      }
    }
    assertEquals(
        List.of(), wide, "snippets wider than " + SNIPPET_WIDTH + " columns: wrap them by hand");
  }

  /**
   * Output is what a run printed, so it isn't made to fit: a line past 80 columns is listed, not
   * failed. The page wraps long lines rather than scroll.
   */
  @Test
  void outputsWiderThanThePageAreListed() throws IOException {
    var wide = new ArrayList<String>();
    for (var kind : List.of("output", "passes", "throws", "warns", "capture")) {
      for (var block : blocks(kind)) {
        block
            .body()
            .lines()
            .filter(line -> line.length() > OUTPUT_WIDTH)
            .forEach(line ->
                wide.add(
                    "%s, %s %s: %d columns"
                        .formatted(block.page(), kind, block.names(), line.length())));
      }
    }
    if (!wide.isEmpty()) {
      System.out.println(
          "warning: output lines wider than " + OUTPUT_WIDTH + " columns, which the page wraps:");
      wide.forEach(line -> System.out.println("  " + line));
    }
  }

  /**
   * Each page's failure, an {@code output} block, is what its property prints with the seed its
   * header names. {@code -Pdocs.write=true} writes them again from the build, and each page's
   * {@code passes} block with them.
   */
  @Test
  void everyFailureShownIsWhatTheBuildPrints() throws IOException, ReflectiveOperationException {
    if (Boolean.getBoolean("docs.write")) {
      for (var page : pages()) {
        writeCaptures(page);
      }
    }
    var blocks = blocks("output");
    assertFalse(blocks.isEmpty(), "no page marks an output");
    for (var block : blocks) {
      var shown = block.body().stripTrailing();
      seedOf(shown, block.names());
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

  /**
   * A {@code throws} block is a run that fails other than with a counterexample, such as a model's
   * outcome that never came up: the method runs with seed {@code 0x5eed} and must throw, its
   * message the block exactly.
   */
  @Test
  void everyErrorShownIsWhatTheBuildThrows() throws IOException, ReflectiveOperationException {
    System.setProperty(Settings.SEED, PASSES_WITH);
    for (var block : blocks("throws")) {
      assertEquals(block.body().stripTrailing(), thrown(block.names()), "the page's error");
    }
  }

  /**
   * A {@code warns} block is a health check's warning, such as {@code slow}: the method runs with
   * seed {@code 0x5eed} and must pass, and what it wrote to stderr must be the block, but for the
   * seconds it took.
   */
  @Test
  void everyWarningShownIsWhatTheBuildWrites() throws IOException, ReflectiveOperationException {
    var blocks = blocks("warns");
    assertFalse(blocks.isEmpty(), "no page marks a warning");
    System.setProperty(Settings.SEED, PASSES_WITH);
    for (var block : blocks) {
      assertEquals(
          masked(block.body().stripTrailing()),
          masked(warned(block.names())),
          "the page's warning");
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

  /**
   * The pages' failures and passes in colour, docs/src/data/colour/{@code class.method.seed}.ansi,
   * each what that property prints with {@code PROPTASTIC_COLOR=always} and that seed, {@value
   * #NO_SEED} for a pinned example's failure, which runs with none. Each {@code output} and {@code
   * passes} block whose run prints colour has one, which is the block once its colour is stripped,
   * and the site shows it in the block's place (docs/src/lib/coloured-output.mjs). A page may also
   * show one itself, importing it for Expressive Code's {@code ansi} language. There's no other
   * capture. {@code -Pdocs.write=true} writes them again from the build, and deletes any no page
   * shows.
   */
  @Test
  void everyColouredCaptureIsWhatTheBuildPrints() throws IOException, ReflectiveOperationException {
    var colour = setting("docs.data").resolve("colour");
    System.setProperty(Setting.COLOR.property(), "always");
    try {
      var wanted = colouredBlocks();
      for (var name : imported()) {
        wanted.putIfAbsent(name, coloured(name));
      }
      if (Boolean.getBoolean("docs.write")) {
        write(colour, wanted);
      }
      var kept = new TreeSet<String>();
      files(colour, ".ansi").forEach(capture -> kept.add(capture.getFileName().toString()));
      assertEquals(wanted.keySet(), kept, "the coloured captures in " + colour);
      for (var capture : wanted.entrySet()) {
        var file = colour.resolve(capture.getKey());
        assertEquals(
            masked(Files.readString(file)),
            masked(capture.getValue()),
            "the coloured capture " + file);
      }
    } finally {
      System.clearProperty(Setting.COLOR.property());
    }
  }

  /** Each page's failure or pass that prints colour, by its capture's name, as it prints now. */
  private static Map<String, String> colouredBlocks()
      throws IOException, ReflectiveOperationException {
    var wanted = new TreeMap<String, String>();
    for (var kind : List.of("output", "passes", "warns")) {
      for (var block : blocks(kind)) {
        // GitHub shows the README without colour, and an agent's format is never coloured for it
        if (block.page().equals("README.md") || AGENT_TOKEN.matcher(block.body()).find()) {
          continue;
        }
        var seed = kind.equals("output") ? shownSeed(block.body(), block.names()) : PASSES_WITH;
        seeded(seed);
        var printed = ranAs(kind, block.names());
        if (!Colour.stripped(printed).equals(printed)) {
          if (!Boolean.getBoolean("docs.write")) {
            assertEquals(
                masked(block.body().stripTrailing()),
                masked(Colour.stripped(printed)),
                block.names());
          }
          wanted.put(captureName(block.names(), seed), printed + "\n");
        }
      }
    }
    return wanted;
  }

  /** What a page's {@code output}, {@code passes} or {@code warns} block's property prints. */
  private static String ranAs(String kind, String property) throws ReflectiveOperationException {
    return switch (kind) {
      case "passes" -> passed(property);
      case "warns" -> warned(property);
      default -> printed(property);
    };
  }

  /** {@code text} with how long a {@code slow} warning says drawing took masked, as runs differ. */
  private static String masked(String text) {
    return SECONDS.matcher(text).replaceAll("${took}…${unit}");
  }

  /** The coloured captures a page imports to show itself, by name. */
  private static Set<String> imported() throws IOException {
    var names = new TreeSet<String>();
    for (var page : pages()) {
      var found = IMPORTED.matcher(Files.readString(page));
      while (found.find()) {
        names.add(found.group("name"));
      }
    }
    return names;
  }

  /** What the capture {@code name}'s property prints with its seed, in colour. */
  private static String coloured(String name) throws ReflectiveOperationException {
    var capture = CAPTURE.matcher(name);
    assertTrue(capture.matches(), "a coloured capture is class.method.seed.ansi, not " + name);
    seeded(capture.group("seed"));
    return printedOrPassed(capture.group("type") + "#" + capture.group("method")) + "\n";
  }

  /** {@code property}'s capture with {@code seed}: {@code class.method.seed.ansi}. */
  private static String captureName(String property, String seed) {
    return property.replace('#', '.') + "." + seed + ".ansi";
  }

  /** Writes each capture {@code wanted} names into {@code colour}, deleting any it doesn't. */
  private static void write(Path colour, Map<String, String> wanted) throws IOException {
    for (var capture : files(colour, ".ansi")) {
      if (!wanted.containsKey(capture.getFileName().toString())) {
        Files.delete(capture);
      }
    }
    for (var capture : wanted.entrySet()) {
      Files.writeString(colour.resolve(capture.getKey()), capture.getValue());
    }
  }

  /** {@code printed} as a page shows it: run under test, its tz database {@link #PAGE_TZDB}. */
  private static String asAPageShowsIt(String printed) {
    return TZDB.matcher(printed.replace(" ./gradlew docsTest --tests ", " ./gradlew test --tests "))
        .replaceAll("${fact}" + PAGE_TZDB);
  }

  /** What {@code class#method} prints: its failure, or the lines it prints as it passes. */
  private static String printedOrPassed(String property) throws ReflectiveOperationException {
    try {
      return passed(property);
    } catch (InvocationTargetException thrown) {
      var failure = assertInstanceOf(PropertyFailure.class, thrown.getCause(), property);
      return asAPageShowsIt(Objects.requireNonNull(failure.getMessage()));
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
    // The agent format fences its data with a token random each run; a page shows it as 0badc0de.
    return AGENT_TOKEN
        .matcher(asAPageShowsIt(Objects.requireNonNull(failure.getMessage())))
        .replaceAll("${end}proptastic-data 0badc0de>>");
  }

  /** The message of what {@code class#method} throws, which isn't a counterexample's report. */
  private static String thrown(String property) throws ReflectiveOperationException {
    var test = instance(property);
    var thrown =
        assertThrows(InvocationTargetException.class, () -> test.method().invoke(test.instance()));
    var cause = Objects.requireNonNull(thrown.getCause(), property);
    assertFalse(cause instanceof PropertyFailure, property + " found a counterexample: an output");
    return Objects.requireNonNull(cause.getMessage(), property + " threw with no message")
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
    // a pass whose coverage is incomplete prints a rerun line, under docsTest as a failure's does
    return asAPageShowsIt(printed.toString(StandardCharsets.UTF_8).stripTrailing());
  }

  /** What the property {@code class#method} writes to stderr, a warning, when it passes. */
  private static String warned(String property) throws ReflectiveOperationException {
    var test = instance(property);
    var warned = new ByteArrayOutputStream();
    var err = System.err;
    System.setErr(new PrintStream(warned, true, StandardCharsets.UTF_8));
    try {
      test.method().invoke(test.instance());
    } finally {
      System.setErr(err);
    }
    // a warning's rerun line names the task that ran it, under docsTest as a failure's does
    return asAPageShowsIt(warned.toString(StandardCharsets.UTF_8).stripTrailing());
  }

  /** A test class's method, and an instance of the class to call it on. */
  private record Instance(Object instance, Method method) {}

  private static Instance instance(String property) throws ReflectiveOperationException {
    // Each block shows what its property prints when it runs alone, a run's first.
    Guides.newRun();
    var parts = property.split("#", 2);
    var type = Class.forName(parts[0]);
    var method = type.getDeclaredMethod(parts[1]);
    method.setAccessible(true);
    return new Instance(made(type), method);
  }

  /** An instance of {@code type}; of a {@code @Nested} class, inside one of the class around it. */
  private static Object made(Class<?> type) throws ReflectiveOperationException {
    var outer = type.getEnclosingClass();
    if (outer == null || Modifier.isStatic(type.getModifiers())) {
      var constructor = type.getDeclaredConstructor();
      constructor.setAccessible(true);
      return constructor.newInstance();
    }
    var constructor = type.getDeclaredConstructor(outer);
    constructor.setAccessible(true);
    return constructor.newInstance(made(outer));
  }

  /**
   * {@code page} with each failure it shows printed again, from the seed in its header, and each
   * pass printed again with seed {@code 0x5eed}.
   */
  private static void writeCaptures(Path page) throws IOException, ReflectiveOperationException {
    var text = Files.readString(page);
    var out = new StringBuilder();
    var block = BLOCK.matcher(text);
    int done = 0;
    while (block.find()) {
      var kind = block.group("kind");
      if (!List.of("output", "passes", "throws", "warns").contains(kind)) {
        continue;
      }
      out.append(text, done, block.start("body"))
          .append(capture(kind, block.group("names"), block.group("body")))
          .append('\n');
      done = block.end("body");
    }
    out.append(text, done, text.length());
    Files.writeString(page, out.toString());
  }

  /** What a page's {@code output}, {@code passes}, {@code throws} or {@code warns} block shows, printed again. */
  private static String capture(String kind, String property, String shown)
      throws ReflectiveOperationException {
    if (kind.equals("passes")) {
      System.setProperty(Settings.SEED, PASSES_WITH);
      return passed(property);
    }
    if (kind.equals("throws")) {
      System.setProperty(Settings.SEED, PASSES_WITH);
      return thrown(property);
    }
    if (kind.equals("warns")) {
      System.setProperty(Settings.SEED, PASSES_WITH);
      var warned = warned(property);
      // the seconds differ every run: a page whose warning is otherwise the same keeps its own
      return masked(warned).equals(masked(shown.stripTrailing())) ? shown.stripTrailing() : warned;
    }
    seedOf(shown, property);
    return printed(property);
  }

  /**
   * Sets the seed {@code shown}'s header names. A pinned example's failure names none, as no seed
   * drew it, and runs with none.
   */
  private static void seedOf(String shown, String property) {
    seeded(shownSeed(shown, property));
  }

  /**
   * The seed {@code shown}'s header names, or {@value #NO_SEED} for a pinned example's failure,
   * which names none.
   */
  private static String shownSeed(String shown, String property) {
    var seed = SEED.matcher(shown);
    if (seed.find()) {
      return seed.group("seed");
    }
    assertTrue(EXAMPLE.matcher(shown).find(), "no seed in the header of " + property);
    return NO_SEED;
  }

  /** Runs what runs next with {@code seed}, or with none for {@value #NO_SEED}. */
  private static void seeded(String seed) {
    if (seed.equals(NO_SEED)) {
      System.clearProperty(Settings.SEED);
    } else {
      System.setProperty(Settings.SEED, seed);
    }
  }

  /** A marked block on a page: its kind, the names after the kind, and the text inside. */
  private record Block(String page, String kind, String names, String body) {}

  /** Every page's blocks of the kind given, in order. */
  private static List<Block> blocks(String kind) throws IOException {
    var found = new ArrayList<Block>();
    for (var page : pages()) {
      var block = BLOCK.matcher(Files.readString(page));
      while (block.find()) {
        if (block.group("kind").equals(kind)) {
          found.add(
              new Block(
                  page.getFileName().toString(), kind, block.group("names"), block.group("body")));
        }
      }
    }
    return found;
  }

  /**
   * Each snippet in src/docs/java, sample-frameworks and the walkthrough's TLA+ spec and Lean model
   * by name, its lines moved left as far as they all go, without {@link #FAILING}'s marks.
   */
  private static Map<String, String> regions() throws IOException {
    var bodies = new HashMap<String, String>();
    sources().forEach((name, region) -> bodies.put(name, region.body()));
    return bodies;
  }

  /** A snippet as a page shows it, and where it starts in its source. */
  private record Region(String body, Path file, int line) {}

  /** Each snippet by name, with its file and the line its body starts on. */
  private static Map<String, Region> sources() throws IOException {
    var sources = new ArrayList<>(files(setting("docs.source"), ".java"));
    sources.addAll(files(setting("docs.kotlin"), ".kt"));
    sources.addAll(files(setting("docs.agent"), ".java"));
    for (var extension : List.of(".java", ".kt", ".kts", ".groovy", ".xml")) {
      sources.addAll(files(setting("docs.samples"), extension));
    }
    for (var extension : List.of(".tla", ".cfg", ".lean")) {
      sources.addAll(files(setting("docs.models"), extension));
    }
    var regions = new HashMap<String, Region>();
    for (var source : sources) {
      var text = Files.readString(source);
      var region = REGION.matcher(text);
      while (region.find()) {
        var name = region.group("name");
        var shown = FAILING.matcher(region.group("body")).replaceAll("");
        var body = shown.stripTrailing().stripIndent() + "\n";
        int line = (int) text.substring(0, region.start("body")).lines().count() + 1;
        var previous = regions.put(name, new Region(body, source, line));
        assertEquals(null, previous, "two snippets named " + name);
      }
    }
    return regions;
  }

  /**
   * Every page whose blocks are held: the site's, and the repository's README, which GitHub and
   * Maven Central show, marking its blocks {@code <!-- output: … -->} as Markdown hides them.
   */
  private static List<Path> pages() throws IOException {
    var pages = new ArrayList<>(files(setting("docs.dir"), ".mdx"));
    pages.add(setting("docs.root").resolve("README.md"));
    return pages;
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
