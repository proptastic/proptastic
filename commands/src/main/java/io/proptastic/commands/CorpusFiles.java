package io.proptastic.commands;

import io.proptastic.core.Corpus;
import io.proptastic.core.FileName;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The corpus, {@code .proptastic/corpus/} under the module: one directory a property, named by its
 * key, each entry a file named by its choices' hash. An entry kept under other domains than the
 * property's now is stale; a directory no property uses is an orphan, which {@code property.txt}
 * describes.
 */
final class CorpusFiles {
  private CorpusFiles() {}

  /** Where the corpus is under a module, unless {@code PROPTASTIC_CORPUS} says. */
  static final String DIR = ".proptastic/corpus";

  static final String DESCRIPTION = "property.txt";

  /** A choice: its value and, after a slash, its bound, unsigned and with no leading zero. */
  private static final Pattern CHOICE =
      Pattern.compile("(?<value>0|[1-9][0-9]{0,19})(?:/(?<bound>0|[1-9][0-9]{0,19}))?");

  /** One property's directory: its key as {@code property.txt} says it, and its entries. */
  record Kept(Path dir, Optional<String> key, List<Entry> entries) {}

  /** One input kept: its hash, its choices' text, its domains' fingerprint, and its input. */
  record Entry(String hash, String choices, String domain) {
    boolean staleUnder(String fingerprint) {
      return !domain.equals(fingerprint);
    }
  }

  /** The directory of the property whose corpus key is {@code key}, under {@code root}. */
  static Path dir(Path root, String key) {
    return root.resolve(FileName.of(key));
  }

  static String fingerprint(String domains) {
    return Corpus.fingerprint(domains);
  }

  /** Every property's directory under {@code root}, in order of their names. */
  static List<Kept> read(Path root) {
    if (!Files.isDirectory(root)) {
      return List.of();
    }
    try (Stream<Path> listed = Files.list(root)) {
      return listed.filter(Files::isDirectory).sorted().map(CorpusFiles::kept).toList();
    } catch (IOException e) {
      throw Failure.Code.DISK.with("couldn't list " + root + ": " + e.getMessage());
    }
  }

  /** {@code dir}'s description and entries, in the order the library replays them. */
  static Kept kept(Path dir) {
    var entries = new ArrayList<Entry>();
    for (var file : Counterexamples.files(dir, ".txt")) {
      var name = file.getFileName().toString();
      var hash = name.substring(0, name.length() - ".txt".length());
      if (!hash.equals("property")) {
        entry(hash, text(file)).ifPresent(entries::add);
      }
    }
    entries.sort(
        Comparator.comparingInt((Entry entry) -> values(entry).length)
            .thenComparing(CorpusFiles::values, Arrays::compare)
            .thenComparing(Entry::hash));
    var key = field(text(dir.resolve(DESCRIPTION)), "key=").filter(said -> !said.isEmpty());
    return new Kept(dir, key, entries);
  }

  private static long[] values(Entry entry) {
    if (entry.choices().isEmpty()) {
      return new long[0];
    }
    return Arrays.stream(entry.choices().split(" "))
        .mapToLong(choice -> Long.parseUnsignedLong(choice.split("/", 2)[0]))
        .toArray();
  }

  /** An entry file's text, none when its choices are missing or break their grammar. */
  static Optional<Entry> entry(String hash, String text) {
    var choices = field(text, "choices=");
    if (choices.isEmpty() || !wellFormed(choices.get())) {
      return Optional.empty();
    }
    return Optional.of(new Entry(hash, choices.get(), field(text, "domain=").orElse("").strip()));
  }

  /** Whether {@code choices} keeps the contract's grammar, each number within 64 bits. */
  static boolean wellFormed(String choices) {
    return choices.isEmpty()
        || Arrays.stream(choices.split(" ", -1)).allMatch(CorpusFiles::wellFormedChoice);
  }

  private static boolean wellFormedChoice(String choice) {
    var matcher = CHOICE.matcher(choice);
    if (!matcher.matches()) {
      return false;
    }
    try {
      Long.parseUnsignedLong(matcher.group("value"));
      var bound = matcher.group("bound");
      if (bound != null) {
        Long.parseUnsignedLong(bound);
      }
      return true;
    } catch (NumberFormatException e) {
      return false;
    }
  }

  private static Optional<String> field(String text, String name) {
    return text.lines()
        .filter(line -> line.startsWith(name))
        .map(line -> line.substring(name.length()))
        .findFirst();
  }

  private static String text(Path file) {
    try {
      return Files.readString(file, StandardCharsets.UTF_8);
    } catch (IOException e) {
      // none there, or a file half-written: the library leaves it out too
      return "";
    }
  }
}
