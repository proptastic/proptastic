package io.proptastic.commands;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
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
 */
record Calls(Path file, String path, String set, boolean ends) {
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

  /** The test sources in the module at {@code dir} that call {@code forAll}, in order of path. */
  static List<Calls> in(Path dir) {
    var found = new ArrayList<Calls>();
    for (var set : Listing.dirs(dir.resolve("src"))) {
      var name = set.getFileName().toString();
      if (!name.equals("main")) {
        LANGUAGES.forEach(language -> add(found, set.resolve(language), name));
      }
    }
    return found;
  }

  private static void add(List<Calls> found, Path root, String set) {
    if (!Files.isDirectory(root)) {
      return;
    }
    try (Stream<Path> files = Files.walk(root)) {
      for (var file : files.filter(Calls::source).sorted().toList()) {
        var code = NOT_CODE.matcher(Files.readString(file, StandardCharsets.UTF_8)).replaceAll(" ");
        if (CALL.matcher(code).find()) {
          var path = root.relativize(file).toString().replace('\\', '/');
          found.add(new Calls(file, path, set, END.matcher(code).find()));
        }
      }
    } catch (IOException e) {
      throw Failure.unreadable(root, String.valueOf(e.getMessage()));
    }
  }

  private static boolean source(Path file) {
    var name = file.getFileName().toString();
    return Files.isRegularFile(file)
        && (name.endsWith(".java") || name.endsWith(".kt") || name.endsWith(".groovy"));
  }
}
