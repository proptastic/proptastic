package io.proptastic.commands;

import io.proptastic.commands.Checkup.Fix;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Why a test file's properties didn't run, as its own text and the build's say it. A run that
 * passes with no property in it leaves nothing on record, so running again says no more: what helps
 * is the line that keeps the file's properties out. Each cause is a fact of the text, said only
 * where it's true of every call in the file; where none is, nothing is guessed.
 *
 * @param builds the build files' text, by name
 * @param all whether these are all there are: no build above or beside this one has a say
 */
record Causes(List<Build> builds, boolean all) {
  /** A build file. */
  record Build(String name, String text) {}

  /**
   * What keeps a file's properties out, and what lets them in.
   *
   * @param detail what does
   * @param fix what undoes it
   * @param function the function that isn't marked as a test, when that's the cause
   * @param finds whether the build finds none of this kind of test, which a run with one disproves
   */
  record Cause(String detail, Fix fix, Optional<String> function, boolean finds) {
    Cause(String detail, String fix) {
      this(detail, Fix.edit(fix), Optional.empty(), false);
    }
  }

  private static final Pattern CALL = Pattern.compile("\\bforAll\\s*[(<]");

  /** A mark's name: {@code Test} of {@code @org.junit.jupiter.api.Test}. */
  private static final Pattern MARK = Pattern.compile("@\\s*(?:\\w+\\.)*(\\w+)");

  private static final Pattern CLASS =
      Pattern.compile("\\b(?:class|interface|record|enum|object)\\b");

  /** A function's name by Kotlin's word for one. */
  private static final Pattern FUN = Pattern.compile("\\bfun\\b\\s*(?:<[^>]*>\\s*)?(`[^`]*`|\\w+)");

  /** The first name with round brackets that isn't a mark's. */
  private static final Pattern METHOD = Pattern.compile("(?<![@.\\w])\\w+(?=\\s*\\()");

  private static final Pattern TAG = Pattern.compile("@Tag\\(\\s*\"([^\"]*)\"");

  /** What chooses the framework Gradle looks for the tests of. */
  private static final Pattern CHOSEN =
      Pattern.compile("useJUnit|useTestNG|useSpock|useKotlinTest");

  private static final Pattern GRADLE_TAGS = Pattern.compile("excludeTags([^)\\n]*)");
  private static final Pattern MAVEN_TAGS = Pattern.compile("<excludedGroups>([^<]*)");

  /** The marks that make nothing a test. */
  private static final Set<String> INERT =
      Set.of("Tag", "DisplayName", "Timeout", "SuppressWarnings");

  private static final Set<String> UNREAD = Set.of("build", "target", "node_modules", "src");

  /** What the build files of the project at {@code dir} say. */
  static Causes of(Path dir) {
    var builds = new ArrayList<Build>();
    try {
      Files.walkFileTree(dir, new BuildFiles(dir, builds));
    } catch (IOException e) {
      throw Failure.unreadable(dir, String.valueOf(e.getMessage()));
    }
    boolean apart = builds.stream().anyMatch(build -> build.text().contains("includeBuild"));
    boolean inside =
        Stream.iterate(dir.getParent(), above -> above != null, Path::getParent)
            .anyMatch(Causes::hasSettings);
    return new Causes(
        List.copyOf(builds), !apart && !inside && !Files.exists(dir.resolve("buildSrc")));
  }

  private static boolean hasSettings(Path dir) {
    return Files.isRegularFile(dir.resolve("settings.gradle"))
        || Files.isRegularFile(dir.resolve("settings.gradle.kts"));
  }

  /** Collects the build files of a project, and none of what it builds or its sources. */
  private static final class BuildFiles extends SimpleFileVisitor<Path> {
    private final Path dir;
    private final List<Build> builds;

    BuildFiles(Path dir, List<Build> builds) {
      this.dir = dir;
      this.builds = builds;
    }

    @Override
    public FileVisitResult preVisitDirectory(Path at, BasicFileAttributes attributes) {
      var name = String.valueOf(at.getFileName());
      return !at.equals(dir) && (UNREAD.contains(name) || name.startsWith("."))
          ? FileVisitResult.SKIP_SUBTREE
          : FileVisitResult.CONTINUE;
    }

    @Override
    public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
      var name = String.valueOf(file.getFileName());
      if (attributes.isRegularFile() && (name.equals("pom.xml") || name.contains(".gradle"))) {
        builds.add(new Build(name, Files.readString(file, StandardCharsets.UTF_8)));
      }
      return FileVisitResult.CONTINUE;
    }
  }

  /**
   * What keeps the properties of the file {@code name} out.
   *
   * @param text its source
   * @param code that without comments and strings
   */
  Optional<Cause> of(String name, String text, String code) {
    var calls = CALL.matcher(code).results().map(at -> Call.at(code.substring(0, at.start())));
    var all = calls.toList();
    for (var mark : List.of("Disabled", "Ignore")) {
      if (all.stream().allMatch(call -> call.has(mark))) {
        return Optional.of(
            new Cause(
                "Every property in " + name + " is in a test marked @" + mark + ".",
                "take @" + mark + " off those that should run"));
      }
    }
    return tagged(name, text, all)
        .or(() -> unmarked(name, text, code, all))
        .or(() -> unfound(text));
  }

  /** The tag every call has that the build leaves out. */
  private Optional<Cause> tagged(String name, String text, List<Call> calls) {
    if (!calls.stream().allMatch(call -> call.has("Tag"))) {
      return Optional.empty();
    }
    var tags = TAG.matcher(text).results().map(tag -> tag.group(1)).toList();
    for (var tag : tags) {
      var detail = name + " has the tag " + tag + ", which the build leaves out.";
      if (leavesOut(GRADLE_TAGS, "[\"']", tag)) {
        var fix = "take " + tag + " out of excludeTags, or run it in a test task of its own";
        return Optional.of(new Cause(detail, fix));
      }
      if (leavesOut(MAVEN_TAGS, "[,|]", tag)) {
        var fix = "take " + tag + " out of excludedGroups, or run it in a profile of its own";
        return Optional.of(new Cause(detail, fix));
      }
    }
    return Optional.empty();
  }

  private boolean leavesOut(Pattern list, String between, String tag) {
    return builds.stream()
        .flatMap(build -> list.matcher(build.text()).results())
        .flatMap(found -> Arrays.stream(found.group(1).split(between, -1)))
        .anyMatch(word -> word.strip().equals(tag));
  }

  /** The function that makes the file's first property, when JUnit runs none of those that do. */
  private static Optional<Cause> unmarked(String name, String text, String code, List<Call> calls) {
    if (!text.contains("org.junit.jupiter.api")
        || !calls.stream().allMatch(call -> call.unmarked(code))) {
      return Optional.empty();
    }
    var function = calls.get(0).name();
    return Optional.of(
        new Cause(
            function + " in " + name + " makes a property, and isn't marked as a test.",
            Fix.edit("put @Test on " + function),
            Optional.of(function),
            false));
  }

  /** That Gradle finds no JUnit 5 test, as no build file chooses a framework. */
  private Optional<Cause> unfound(String text) {
    boolean chosen = builds.stream().anyMatch(build -> CHOSEN.matcher(build.text()).find());
    if (!all || chosen || !text.contains("org.junit.jupiter")) {
      return Optional.empty();
    }
    return builds.stream()
        .filter(build -> build.name().startsWith("build.gradle"))
        .findFirst()
        .map(build ->
            new Cause(
                "Gradle looks for JUnit 4's tests, and these are JUnit 5's.",
                Fix.edit("add useJUnitPlatform() to the test task in " + build.name()),
                Optional.empty(),
                true));
  }

  /** Whether {@code code} has {@code name} as a word of its own. */
  static long named(String code, String name) {
    return Pattern.compile("(?<!\\w)" + Pattern.quote(name) + "(?!\\w)")
        .matcher(code)
        .results()
        .count();
  }

  /**
   * A call that makes a property, by the function it's in.
   *
   * @param name the function's name; empty where it's in none that's known
   * @param marks what's before the name: its marks and its words
   * @param classes what's before each class it's in
   */
  private record Call(String name, String marks, List<String> classes) {
    /** The call after {@code before}, all of the file's code that precedes it. */
    static Call at(String before) {
      var name = "";
      var marks = "";
      var classes = new ArrayList<String>();
      boolean inClass = false;
      for (var header : headers(before)) {
        if (name.isEmpty()) {
          int at = function(header, inClass);
          if (at >= 0) {
            var named = Pattern.compile("`[^`]*`|\\w+").matcher(header);
            name = named.find(at) ? named.group().replace("`", "") : "";
            marks = header.substring(0, at);
          }
        }
        inClass = CLASS.matcher(header).find();
        if (inClass) {
          classes.add(header);
        }
      }
      return new Call(name, marks, classes);
    }

    boolean has(String mark) {
      return Stream.concat(Stream.of(marks), classes.stream())
          .flatMap(text -> MARK.matcher(text).results())
          .anyMatch(found -> found.group(1).equals(mark));
    }

    /**
     * Whether its function is one JUnit doesn't run: it has no mark that could make it a test, and
     * nothing else in {@code code} calls it.
     */
    boolean unmarked(String code) {
      return !name.isEmpty()
          && named(code, name) == 1
          && !name.startsWith("test")
          && MARK.matcher(marks).results().allMatch(mark -> INERT.contains(mark.group(1)))
          && classes.stream().noneMatch(header -> header.contains("@Test"));
    }
  }

  /**
   * Where the function's name starts in {@code header}, when it's one's: after {@code fun}, or in
   * Java by its place, straight in a class; else -1.
   */
  private static int function(String header, boolean inClass) {
    var fun = FUN.matcher(header);
    if (fun.find()) {
      return fun.start(1);
    }
    var flat = flat(header);
    var method = METHOD.matcher(flat);
    return inClass && method.find() && !flat.substring(0, method.start()).contains("=")
        ? method.start()
        : -1;
  }

  /** {@code header} with a space for each character inside round brackets. */
  private static String flat(String header) {
    var flat = new StringBuilder();
    int depth = 0;
    for (int at = 0; at < header.length(); at++) {
      char each = header.charAt(at);
      depth -= each == ')' ? 1 : 0;
      flat.append(depth > 0 ? ' ' : each);
      depth += each == '(' ? 1 : 0;
    }
    return flat.toString();
  }

  /**
   * What's before each brace {@code code} ends inside of, from its last statement or block on, the
   * outermost first; then what's after the last, a function with no braces of its own.
   */
  private static List<String> headers(String code) {
    var braces = new Braces();
    for (int at = 0; at < code.length(); at++) {
      braces.read(code.charAt(at), at);
    }
    var starts = new ArrayList<String>();
    var open = List.copyOf(braces.open);
    for (int each = 0; each < open.size(); each++) {
      boolean last = each == open.size() - 1;
      int end = last ? code.length() : open.get(each + 1).brace;
      starts.add(code.substring(open.get(each).start, end));
    }
    return starts;
  }

  /** The braces code is inside of as it's read, the outermost first, the file itself before all. */
  private static final class Braces {
    private final Deque<Block> open = new ArrayDeque<>(List.of(new Block(-1)));

    void read(char each, int at) {
      var block = open.getLast();
      switch (each) {
        case '(' -> block.round++;
        case ')' -> block.round--;
        case ';' -> block.ends(at);
        case '{' -> open.addLast(new Block(at));
        case '}' -> {
          if (open.size() > 1) {
            open.removeLast();
            open.getLast().ends(at);
          }
        }
        default -> {}
      }
    }
  }

  /** A block being read: where its brace is, and where the statement it's at starts. */
  private static final class Block {
    private final int brace;
    private int start;
    private int round;

    Block(int brace) {
      this.brace = brace;
      this.start = brace + 1;
    }

    /** A statement ends at {@code at}, unless it's in round brackets, as a lambda's are. */
    void ends(int at) {
      if (round <= 0) {
        start = at + 1;
      }
    }
  }
}
