package io.proptastic.fuzz;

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
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;

/**
 * The inputs a search kept, in a fuzz-only area beside the corpus, {@code .proptastic/fuzz/<name>/}
 * in the project, the name the property's {@link FileName}, so the next search of a property starts
 * from them, in this worker, the next, or the next night's after a clean (decision 56). Each is a
 * file named by its choices' hash holding {@code choices=} and the choices' text. It isn't the
 * corpus, {@code .proptastic/corpus/}, which every run replays: a search keeps far more than a run
 * should.
 */
final class Kept {
  /** Where a worker keeps them: relative, so in the project the CLI starts it in. */
  static final Path BY_DEFAULT = Path.of(".proptastic", "fuzz");

  private final Path root;

  /** The inputs kept under {@code root}, {@link #BY_DEFAULT} for a worker. */
  Kept(Path root) {
    this.root = root;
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

  /** Writes what a search kept for {@code property}, each input once. */
  void write(String property, List<TypedChoices> kept) {
    var dir = dir(property);
    try {
      ProjectFolder.createDirectories(dir);
      for (var choices : kept) {
        var text = choices.text();
        var file = dir.resolve(hash(text) + ".txt");
        if (!Files.exists(file)) {
          Files.writeString(file, "choices=" + text + "\n", StandardCharsets.UTF_8);
        }
      }
    } catch (IOException e) {
      System.err.println("proptastic-fuzz: couldn't write " + dir + ": " + e.getMessage());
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
