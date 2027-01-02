package io.proptastic.commands;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * A test source that calls {@code forAll}, by its code alone: a call in a comment or a string isn't
 * one.
 *
 * @param file the file
 * @param path its path under its source root, {@code com/example/SortTest.java}, as the manifest's
 *     {@code at} has it
 * @param set the source set it's in, {@code test}
 * @param ends whether anything in it ends a chain, so its properties run
 * @param keptOut what its text or the build's says keeps its properties out of a run
 */
record Calls(Path file, String path, String set, boolean ends, Optional<Causes.Cause> keptOut) {
  private static final List<String> LANGUAGES = List.of("java", "kotlin", "groovy");

  /** What code isn't: a text block, a string, a character, or a comment. */
  private static final Pattern NOT_CODE =
      Pattern.compile(
          "(?s)\"\"\".*?(?:\"\"\"|\\z)|\"(?:\\\\.|[^\"\\\\\\n])*\"?|'(?:\\\\.|[^'\\\\\\n])'"
              + "|//[^\\n]*|/\\*.*?(?:\\*/|\\z)");

  private static final Pattern CALL = Pattern.compile("\\bforAll\\s*[(<]");

  /** What ends a chain: {@code .check}, {@code .checkOrdering} or {@code .follows}. */
  private static final Pattern END = Pattern.compile("\\.\\s*(?:check|follows)");

  /** The class it's named for: {@code com.example.SortTest}. */
  String className() {
    return path.substring(0, path.lastIndexOf('.')).replace('/', '.');
  }

  /** The class's own name, {@code SortTest}. */
  String simpleName() {
    return className().substring(className().lastIndexOf('.') + 1);
  }

  /**
   * The test sources in the module at {@code dir} that call {@code forAll}, in order of path, each
   * with what {@code causes} says keeps it out of a run.
   */
  static List<Calls> in(Path dir, Causes causes) {
    var sources = new ArrayList<Source>();
    for (var set : Listing.dirs(dir.resolve("src"))) {
      var name = set.getFileName().toString();
      if (!name.equals("main")) {
        LANGUAGES.forEach(language -> sources.addAll(sources(name, set.resolve(language))));
      }
    }
    return sources.stream()
        .filter(source -> CALL.matcher(source.code()).find())
        .map(source -> source.calls(causes, sources))
        .toList();
  }

  private static List<Source> sources(String set, Path root) {
    if (!Files.isDirectory(root)) {
      return List.of();
    }
    try (Stream<Path> files = Files.walk(root)) {
      var sources = new ArrayList<Source>();
      for (var file : files.filter(Calls::source).sorted().toList()) {
        var text = Files.readString(file, StandardCharsets.UTF_8);
        sources.add(new Source(set, root, file, text, NOT_CODE.matcher(text).replaceAll(" ")));
      }
      return sources;
    } catch (IOException e) {
      throw Failure.unreadable(root, String.valueOf(e.getMessage()));
    }
  }

  /**
   * A test source.
   *
   * @param set the source set it's in
   * @param root its source root, {@code src/test/java}
   * @param file the file
   * @param text what's in it
   * @param code that without comments and strings
   */
  private record Source(String set, Path root, Path file, String text, String code) {
    Calls calls(Causes causes, List<Source> all) {
      var path = root.relativize(file).toString().replace('\\', '/');
      // a function that's no test makes a property for the test in another file that calls it
      var keptOut =
          causes
              .of(file.getFileName().toString(), text, code)
              .filter(cause -> cause.function().filter(name -> calledIn(all, name)).isEmpty());
      return new Calls(file, path, set, END.matcher(code).find(), keptOut);
    }

    private boolean calledIn(List<Source> all, String function) {
      return all.stream()
          .filter(source -> !source.file().equals(file))
          .anyMatch(source -> Causes.named(source.code(), function) > 0);
    }
  }

  private static boolean source(Path file) {
    var name = file.getFileName().toString();
    return Files.isRegularFile(file)
        && (name.endsWith(".java") || name.endsWith(".kt") || name.endsWith(".groovy"));
  }
}
