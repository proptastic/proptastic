package io.proptastic.commands;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * A test class a run runs whole beside the properties it chose, so a property added since the
 * manifest was written is registered, as proptastic-rs's {@code run} finds them: each class whose
 * source starts a property, calling {@code forAll}, {@code orderLaws} or {@code equalityLaws}, and
 * changed since its module's manifest. It runs under the task of a property it has, else, on
 * Gradle, the task its source set is named for, {@code docsTest} for {@code src/docsTest}.
 *
 * @param module the module it's in
 * @param className the class, {@code com.example.SortTest}
 * @param task the test task it runs under, when it's known
 */
public record Whole(Module module, String className, Optional<String> task) {
  private static final List<String> LANGUAGES = List.of("java", "kotlin", "groovy");

  /** The words that start a property: {@code forAll}, and the laws (decisions 150 and 151). */
  private static final List<String> STARTS = List.of("forAll", "orderLaws", "equalityLaws");

  /**
   * The classes to run whole in {@code modules}, among the properties {@code known}; {@code gradle}
   * when a source set names its task.
   */
  static List<Whole> added(List<Module> modules, List<Module.Known> known, boolean gradle) {
    var whole = new ArrayList<Whole>();
    for (var module : modules) {
      var manifest = module.files().resolve(Manifest.FILE);
      long written;
      try {
        written = Files.getLastModifiedTime(manifest).toMillis();
      } catch (IOException e) {
        continue;
      }
      for (var changed : changed(module.dir(), written)) {
        var had =
            known.stream()
                .filter(each -> each.module().equals(module))
                .filter(each -> each.property().className().equals(changed.className()))
                .findFirst()
                .flatMap(each -> each.property().task());
        var task = had.or(() -> gradle ? Optional.of(changed.set()) : Optional.empty());
        whole.add(new Whole(module, changed.className(), task));
      }
    }
    return whole;
  }

  /** A source changed: its class, and the source set it's in. */
  private record Changed(String className, String set) {}

  /** The test sources in {@code module} changed since {@code since} that start a property. */
  private static List<Changed> changed(Path module, long since) {
    var found = new ArrayList<Changed>();
    for (var set : Listing.dirs(module.resolve("src"))) {
      var name = set.getFileName().toString();
      if (name.equals("main")) {
        continue;
      }
      for (var language : LANGUAGES) {
        var root = set.resolve(language);
        sources(root, since).forEach(file -> found.add(new Changed(className(root, file), name)));
      }
    }
    return found;
  }

  private static List<Path> sources(Path root, long since) {
    if (!Files.isDirectory(root)) {
      return List.of();
    }
    try (Stream<Path> files = Files.walk(root)) {
      return files
          .filter(Files::isRegularFile)
          .filter(file -> file.getFileName().toString().contains("."))
          .filter(file -> newer(file, since) && startsProperty(file))
          .sorted()
          .toList();
    } catch (IOException e) {
      return List.of();
    }
  }

  private static boolean newer(Path file, long since) {
    try {
      return Files.getLastModifiedTime(file).toMillis() > since;
    } catch (IOException e) {
      return false;
    }
  }

  private static boolean startsProperty(Path file) {
    try {
      var text = Files.readString(file, StandardCharsets.UTF_8);
      return STARTS.stream().anyMatch(text::contains);
    } catch (IOException e) {
      return false;
    }
  }

  /** {@code com/example/SortTest.java} under {@code root} as {@code com.example.SortTest}. */
  private static String className(Path root, Path file) {
    var name = root.relativize(file).toString().replace('\\', '/');
    return name.substring(0, name.lastIndexOf('.')).replace('/', '.');
  }
}
