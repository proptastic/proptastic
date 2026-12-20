package io.proptastic.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemNotFoundException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * The line of the test's source a failure came from, shown above the assertion's own message
 * (decision 191): AssertJ, JUnit and Truth see only values, so the line says what was asserted.
 *
 * <pre>
 * ↳ assertThat(sorted).hasSameSizeAs(xs)   SortTest.java:20
 * Expected size: 2 but was: 1
 * </pre>
 *
 * The line is the highest frame of the stack in the test's class, or a class nested in it, a
 * lambda's or a helper's, unless proptastic's own code threw above it, as a law's check does; its
 * file is found under the project's source roots, {@code src/<set>/<language>/} as Gradle and Maven
 * lay them out, by the class's package. Where there's no such frame, or the file can't be found or
 * read, there's no line, and the failure is as before.
 */
final class SourceLine {
  /** What a source line starts with, as Swift Testing marks what it adds under an issue. */
  static final String MARK = "↳ ";

  /** Between the statement and its place. */
  private static final String GAP = "   ";

  /** The languages a source set's folders are named for. */
  private static final List<String> LANGUAGES = List.of("java", "kotlin", "groovy", "scala");

  /** How many folders up from the test's classes a project's {@code src} is looked for. */
  private static final int UP = 6;

  private SourceLine() {}

  /**
   * The line {@code failure} came from in {@code test}'s source, cut to {@code width}, when it can
   * be found: none for proptastic's own failures, which say what failed themselves.
   */
  static Optional<String> of(Throwable failure, Class<?> test, int width) {
    if (ours(failure.getClass().getName())) {
      return Optional.empty();
    }
    var outermost = outermost(test).getName();
    for (var frame : failure.getStackTrace()) {
      if (within(frame, outermost)) {
        return frame.getLineNumber() > 0 && frame.getFileName() != null
            ? shown(frame, test, width)
            : Optional.empty();
      }
      if (ours(frame.getClassName())) {
        // thrown by proptastic, a law's check say, which says what failed itself
        return Optional.empty();
      }
    }
    return Optional.empty();
  }

  /**
   * Whether {@code frame} is a lambda's, javac's or Kotlin's, by the name its compiler gives it.
   */
  private static boolean lambda(StackTraceElement frame) {
    return TestFrames.enclosing(frame.getMethodName()).isPresent();
  }

  private static boolean ours(String type) {
    return type.startsWith("io.proptastic.");
  }

  private static Class<?> outermost(Class<?> type) {
    var outermost = type;
    while (outermost.getEnclosingClass() != null) {
      outermost = outermost.getEnclosingClass();
    }
    return outermost;
  }

  private static boolean within(StackTraceElement frame, String outermost) {
    var type = frame.getClassName();
    return type.equals(outermost) || type.startsWith(outermost + "$");
  }

  private static Optional<String> shown(StackTraceElement frame, Class<?> test, int width) {
    var file = String.valueOf(frame.getFileName());
    var place = file + ":" + frame.getLineNumber();
    return source(frame, test)
        .flatMap(lines -> Statement.at(lines, frame.getLineNumber(), lambda(frame)))
        .map(statement -> laidOut(Show.visible(statement), place, width));
  }

  /**
   * {@code ↳ statement place}, the statement cut with {@code …} where the whole would pass {@code
   * width}, so the place always shows.
   */
  static String laidOut(String statement, String place, int width) {
    int room = Math.max(1, width - MARK.length() - GAP.length() - place.length());
    var points = statement.codePoints().toArray();
    var said = points.length <= room ? statement : new String(points, 0, room - 1) + "…";
    return MARK + said + GAP + place;
  }

  /** The lines of the file {@code frame} is in, when it's under one of the source roots. */
  private static Optional<List<String>> source(StackTraceElement frame, Class<?> test) {
    var type = frame.getClassName();
    int dot = type.lastIndexOf('.');
    var folder = dot < 0 ? "" : type.substring(0, dot).replace('.', '/') + "/";
    var relative = folder + frame.getFileName();
    for (var root : roots(test)) {
      try {
        var file = root.resolve(relative);
        if (Files.isRegularFile(file)) {
          return Optional.of(Files.readAllLines(file, StandardCharsets.UTF_8));
        }
      } catch (InvalidPathException | CharacterCodingException e) {
        return Optional.empty();
      } catch (IOException | UncheckedIOException | SecurityException e) {
        // an unreadable file says nothing: the failure goes without the line
      }
    }
    return Optional.empty();
  }

  /**
   * The source roots, {@code src/*}/{@code java} and the like, in the working folder, where Gradle
   * and Maven run a project's tests, and in each folder above the test's classes.
   */
  private static List<Path> roots(Class<?> test) {
    var roots = new ArrayList<Path>();
    var own = ownSet(test);
    for (var project : projects(test)) {
      try (Stream<Path> sets = Files.list(project.resolve("src"))) {
        sets.sorted(
                Comparator.comparing((Path set) -> !set.getFileName().toString().equals(own))
                    .thenComparing(Comparator.naturalOrder()))
            .forEach(set ->
                LANGUAGES.stream()
                    .map(set::resolve)
                    .filter(Files::isDirectory)
                    .forEach(roots::add));
      } catch (IOException | UncheckedIOException | SecurityException e) {
        // a folder with no src isn't a project
      }
    }
    return roots;
  }

  /**
   * The source set {@code test}'s class was compiled from, by the folder it was loaded from:
   * Gradle's {@code build/classes/java/test}, Maven's {@code target/test-classes}. Its folder is
   * looked in first, as two sets may each have a file of the class's name, a sample's variants.
   */
  static String ownSet(Class<?> test) {
    return loadedFrom(test).map(SourceLine::setOf).orElse("test");
  }

  /** The source set the classes in {@code classes} were compiled from, by the folder's name. */
  static String setOf(Path classes) {
    var name = String.valueOf(classes.getFileName());
    return switch (name) {
      case "test-classes" -> "test";
      case "classes" -> "main";
      default -> name;
    };
  }

  /** The working folder, then the folders above where {@code test}'s class was loaded from. */
  private static List<Path> projects(Class<?> test) {
    var projects = new ArrayList<Path>();
    projects.add(Path.of("").toAbsolutePath());
    loadedFrom(test)
        .ifPresent(classes -> {
          var at = classes;
          for (int up = 0; up < UP && at != null; up++) {
            if (!projects.contains(at) && Files.isDirectory(at.resolve("src"))) {
              projects.add(at);
            }
            at = at.getParent();
          }
        });
    return projects;
  }

  private static Optional<Path> loadedFrom(Class<?> test) {
    try {
      var source = test.getProtectionDomain().getCodeSource();
      return source == null || source.getLocation() == null
          ? Optional.empty()
          : Optional.of(Path.of(source.getLocation().toURI()).toAbsolutePath());
    } catch (URISyntaxException
        | IllegalArgumentException
        | FileSystemNotFoundException
        | SecurityException e) {
      return Optional.empty();
    }
  }
}
