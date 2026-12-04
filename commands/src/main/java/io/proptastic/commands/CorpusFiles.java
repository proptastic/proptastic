package io.proptastic.commands;

import io.proptastic.core.Corpus;
import io.proptastic.core.FileName;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * The corpus, {@code .proptastic/corpus/} under the project ({@code PROPTASTIC_CORPUS}): one
 * directory a property, named by its corpus key, each entry a file named by its choices' hash. An
 * entry found under other domains than the property's now is stale, as its choices decode to
 * another input; {@code property.txt} names the key and the domains' shape, so a directory no
 * property uses, an orphan, can be found.
 */
final class CorpusFiles {
  private CorpusFiles() {}

  /** Where the corpus is under the project, unless {@code PROPTASTIC_CORPUS} says. */
  static final String DIR = ".proptastic/corpus";

  static final String DESCRIPTION = "property.txt";

  /** Fewer choices first, then the lower value at the first place they differ. */
  private static final Comparator<Entry> REPLAYED =
      Comparator.comparingInt((Entry entry) -> entry.choices().size())
          .thenComparing(CorpusFiles::shortlex)
          .thenComparing(Entry::hash);

  /**
   * One property's directory.
   *
   * @param property what {@code property.txt} says, when there is one
   * @param entries its entries, in the order the library replays them
   */
  record Kept(Path dir, Optional<Description> property, List<Entry> entries) {}

  /** {@code property.txt}: the property's key, its domains' fingerprint and their shape. */
  record Description(String key, String domain, String shape) {}

  /**
   * One input kept.
   *
   * @param hash its file's name without {@code .txt}
   * @param domain the fingerprint of the domains it was found under; empty from before them
   * @param input the input as the failure printed it, for a person; empty when the file has none
   */
  record Entry(String hash, Choices choices, String domain, String input) {
    /** Whether the domains, whose fingerprint is now {@code fingerprint}, changed since. */
    boolean staleUnder(String fingerprint) {
      return !domain.equals(fingerprint);
    }
  }

  /**
   * The directory of the property whose corpus key is {@code key}, under the corpus {@code root}.
   */
  static Path dir(Path root, String key) {
    return root.resolve(FileName.of(key));
  }

  /** The fingerprint of domains of {@code shape}, as the manifest's {@code domains} gives it. */
  static String fingerprint(String shape) {
    return Corpus.fingerprint(shape);
  }

  /** An entry's name: 16 hex digits of the SHA-256 of its {@code choices=} line as written. */
  static String hash(Choices choices) {
    try {
      var digest =
          MessageDigest.getInstance("SHA-256")
              .digest(("choices=" + choices.text()).getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest, 0, 8);
    } catch (NoSuchAlgorithmException e) {
      // every JVM has SHA-256: the Java SE specification requires it
      throw new IllegalStateException(e);
    }
  }

  /** Every property's directory under the corpus {@code root}, in order of their names. */
  static List<Kept> read(Path root) {
    return Listing.dirs(root).stream().map(CorpusFiles::kept).toList();
  }

  /**
   * The property's directory {@code dir}: its description and its entries. A file that isn't an
   * entry, half-written or foreign, is left out, as the library leaves it out.
   */
  static Kept kept(Path dir) {
    var description = described(dir.resolve(DESCRIPTION));
    var entries = new ArrayList<Entry>();
    for (var file : Listing.files(dir, ".txt")) {
      var name = file.getFileName().toString();
      var hash = name.substring(0, name.length() - ".txt".length());
      if (!hash.equals("property")) {
        entry(hash, textOrNone(file)).ifPresent(entries::add);
      }
    }
    entries.sort(REPLAYED);
    return new Kept(dir, description, List.copyOf(entries));
  }

  /** An entry file's text; none when it holds no choices it can read. */
  static Optional<Entry> entry(String hash, String text) {
    var choices = field(text, "choices=");
    if (choices.isEmpty()) {
      return Optional.empty();
    }
    try {
      return Optional.of(
          new Entry(
              hash,
              Choices.parse(choices.get()),
              field(text, "domain=").orElse("").strip(),
              field(text, "input=").orElse("").strip().replace("\\n", "\n")));
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
  }

  private static Optional<Description> described(Path file) {
    String text;
    try {
      text = Files.readString(file, StandardCharsets.UTF_8);
    } catch (NoSuchFileException e) {
      return Optional.empty();
    } catch (IOException e) {
      throw Failure.unreadable(file, String.valueOf(e.getMessage()));
    }
    return Optional.of(
        new Description(
            field(text, "key=").orElse(""),
            field(text, "domain=").orElse(""),
            field(text, "shape=").orElse("")));
  }

  /** The first line starting {@code name}, after it, a carriage return before its end taken. */
  private static Optional<String> field(String text, String name) {
    return text.lines()
        .map(line -> line.endsWith("\r") ? line.substring(0, line.length() - 1) : line)
        .filter(line -> line.startsWith(name))
        .map(line -> line.substring(name.length()))
        .findFirst();
  }

  private static int shortlex(Entry one, Entry other) {
    var mine = one.choices().values();
    var theirs = other.choices().values();
    for (int index = 0; index < Math.min(mine.size(), theirs.size()); index++) {
      int compared = Long.compareUnsigned(mine.get(index), theirs.get(index));
      if (compared != 0) {
        return compared;
      }
    }
    return Integer.compare(mine.size(), theirs.size());
  }

  private static String textOrNone(Path file) {
    try {
      return Files.readString(file, StandardCharsets.UTF_8);
    } catch (IOException e) {
      // a file half-written, or not text: the library leaves it out too
      return "";
    }
  }
}
