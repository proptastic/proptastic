package io.proptastic.fuzz;

import io.proptastic.Fuzzing;
import io.proptastic.core.FileName;
import io.proptastic.core.ProjectFolder;
import io.proptastic.core.TypedChoices;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * The inputs a search kept, in a fuzz-only area beside the corpus, {@code .proptastic/fuzz/<name>/}
 * in the project, the name the property's {@link FileName}, so the next search of a property starts
 * from them, in this worker, the next, or the next night's after a clean (decision 56). Each is a
 * file named by its choices' hash holding {@code choices=} and the choices' text. It isn't the
 * corpus, {@code .proptastic/corpus/}, which every run replays: a search keeps far more than a run
 * should. A property keeps at most {@code PROPTASTIC_FUZZ_KEEP} inputs, and past that the least
 * useful go first (decision 99).
 */
final class Kept {
  /** Where a worker keeps them: relative, so in the project the CLI starts it in. */
  static final Path BY_DEFAULT = Path.of(".proptastic", "fuzz");

  private final Path root;

  /** The most inputs a property keeps. */
  private final int cap;

  /** The inputs kept under {@code root}, {@link #BY_DEFAULT} for a worker, at most {@code cap}. */
  Kept(Path root, int cap) {
    this.root = root;
    this.cap = cap;
  }

  /**
   * The directory of the property whose manifest id is {@code property}: named by its {@link
   * FileName}, safe on every system and no other property's.
   */
  Path dir(String property) {
    return root.resolve(FileName.of(property));
  }

  /** What was kept for {@code property}, in order of the files' names; none when nothing was. */
  List<TypedChoices> read(String property) {
    var dir = dir(property);
    if (!Files.isDirectory(dir)) {
      return List.of();
    }
    var read = new ArrayList<TypedChoices>();
    try (Stream<Path> files = Files.list(dir)) {
      for (var file : files.sorted().toList()) {
        Files.readAllLines(file, StandardCharsets.UTF_8).stream()
            .filter(line -> line.startsWith("choices="))
            .findFirst()
            .ifPresent(line -> parsed(line.substring("choices=".length()), read));
      }
    } catch (IOException e) {
      System.err.println("proptastic-fuzz: couldn't read " + dir + ": " + e.getMessage());
    }
    return read;
  }

  private static void parsed(String text, List<TypedChoices> into) {
    try {
      into.add(TypedChoices.parse(text));
    } catch (IllegalArgumentException refused) {
      // a file it can't read is left out, as the corpus leaves one out
    }
  }

  /**
   * Writes what a search kept for {@code property}, each input once. Past the cap, the least useful
   * go first: the inputs there already that the search didn't keep, as they reached nothing the
   * rest didn't; then those it kept that first reached the fewest features, the longest first, then
   * the latest. A search that found a counterexample stopped before it ran every input there, so
   * those it didn't keep are kept still, and only its own past the cap go.
   */
  void write(String property, Fuzzing.Result search) {
    if (cap == 0) {
      return;
    }
    var dir = dir(property);
    try {
      ProjectFolder.createDirectories(dir);
      var files = files(search);
      var there = there(dir);
      var keep = keep(search, files.keySet(), there);
      for (var name : there) {
        if (!keep.contains(name)) {
          Files.deleteIfExists(dir.resolve(name));
        }
      }
      for (var file : files.entrySet()) {
        var at = dir.resolve(file.getKey());
        if (keep.contains(file.getKey()) && !Files.exists(at)) {
          Files.writeString(at, "choices=" + file.getValue() + "\n", StandardCharsets.UTF_8);
        }
      }
    } catch (IOException e) {
      System.err.println("proptastic-fuzz: couldn't write " + dir + ": " + e.getMessage());
    }
  }

  /** The search's inputs by their files' names, the most useful first, each once. */
  private static Map<String, String> files(Fuzzing.Result search) {
    var files = new LinkedHashMap<String, String>();
    for (int place : mostUsefulFirst(search.kept(), search.reached())) {
      var text = search.kept().get(place).text();
      files.putIfAbsent(hash(text) + ".txt", text);
    }
    return files;
  }

  /**
   * The files to keep: after a search that ran to its end, at most the cap, its own first; after
   * one that found a counterexample, every file there, and its own while they fit.
   */
  private Set<String> keep(Fuzzing.Result search, Collection<String> searched, List<String> there) {
    var keep = search.found() ? new HashSet<>(there) : keep(searched, there);
    searched.stream()
        .filter(name -> !keep.contains(name))
        .limit(Math.max(0, cap - keep.size()))
        .toList()
        .forEach(keep::add);
    return keep;
  }

  /**
   * The files to keep, at most the cap: the search's, most useful first, then those already there
   * it didn't keep, in order of their names.
   */
  private Set<String> keep(Collection<String> searched, List<String> there) {
    var keep = new HashSet<String>();
    searched.stream().limit(cap).forEach(keep::add);
    there.stream()
        .filter(name -> !searched.contains(name))
        .limit(Math.max(0, cap - keep.size()))
        .forEach(keep::add);
    return keep;
  }

  /**
   * The places of {@code kept}, the most useful first: the most features first reached, then the
   * fewest choices' text, then the earliest.
   */
  private static List<Integer> mostUsefulFirst(List<TypedChoices> kept, List<Integer> reached) {
    return IntStream.range(0, kept.size())
        .boxed()
        .sorted(
            Comparator.comparingInt((Integer place) -> -reached.get(place))
                .thenComparingInt(place -> kept.get(place).text().length())
                .thenComparingInt(place -> place))
        .toList();
  }

  /** The inputs' files in {@code dir} now, by name, in order. */
  private static List<String> there(Path dir) throws IOException {
    try (Stream<Path> files = Files.list(dir)) {
      return files
          .map(file -> file.getFileName().toString())
          .filter(name -> name.endsWith(".txt"))
          .sorted()
          .toList();
    }
  }

  private static String hash(String text) {
    try {
      var digest =
          MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest, 0, 8);
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }
}
