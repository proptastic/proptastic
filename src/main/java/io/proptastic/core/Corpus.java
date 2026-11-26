package io.proptastic.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Inputs worth trying first: one directory per property, {@code <corpus>/<key>/}. The key is the
 * test's class and signature, {@code com.example.FieldsProperties#roundTrip()}, with mutastic's
 * {@code __m7} taken off the class, so its renamed copies share the directory; or the property's
 * own {@code .id("…")}, which keeps the corpus through a rename or a move. Each entry is one file,
 * named by the hash of its typed choice sequence, so the same input found twice is one entry, and
 * two machines that find it write the same file:
 *
 * <pre>
 * proptastic.corpus/v1
 * choices=1/1 124/255 0/1
 * domain=3f1c0a9e2b7d4c65
 * input=xs = [124]
 * </pre>
 *
 * <p>{@code choices} replays through {@link Choices#replay} exactly as a saved failure does. {@code
 * domain} is the fingerprint of the property's domains when the entry was found or last caught
 * something: an entry under another fingerprint is <em>stale</em>, as its choices now decode to
 * another input. It still replays, and catching something re-stamps it. {@code input} is the input
 * as the failure printed it, for a person reading the directory. Neither is part of the hash.
 *
 * <p>{@code property.txt} in the directory names the key and the domains' shape, for a person, and
 * for a pruning pass to find a directory no property uses any more (an orphan).
 *
 * <p>Entries replay in shortlex order of their choices (fewer choices first, then smaller ones), so
 * the order is the same on every machine and doesn't depend on when each entry was written.
 */
public final class Corpus {
  public static final String HEADER = "proptastic.corpus/v1";

  private final Path dir;

  private Corpus(Path dir) {
    this.dir = dir;
  }

  /** The corpus of the property with {@code key} (see {@link #key}), under {@code root}. */
  public static Corpus of(Path root, String key) {
    return new Corpus(root.resolve(key.replaceAll("[^A-Za-z0-9._#-]", "_")));
  }

  /** mutastic's renamed copy of a test class, {@code FieldsProperties__m7}. */
  private static final java.util.regex.Pattern RENAMED = java.util.regex.Pattern.compile("__m\\d+");

  /**
   * The property's key: its own {@code id} if it says one, else its class, without mutastic's
   * {@code __m7}, and signature, {@code com.example.FieldsProperties#roundTrip()}. Two properties
   * with one signature in two classes have two corpora.
   */
  public static String key(String className, String signature, Optional<String> id) {
    return id.map(said -> "id." + said)
        .orElseGet(() -> RENAMED.matcher(className).replaceAll("") + "#" + signature);
  }

  /** Writes {@code property.txt}, unless it already says this: the key and the domains' shape. */
  public void describe(String key, String fingerprint, String shape) {
    var file = dir.resolve("property.txt");
    var said = "key=" + key + "\ndomain=" + fingerprint + "\nshape=" + shape + "\n";
    try {
      if (Files.isRegularFile(file)
          && Files.readString(file, StandardCharsets.UTF_8).equals(said)) {
        return;
      }
      Files.createDirectories(dir);
      var temp = Files.createTempFile(dir, "property", ".tmp");
      Files.writeString(temp, said, StandardCharsets.UTF_8);
      Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } catch (IOException | RuntimeException e) {
      // a description that can't be written never fails the test
    }
  }

  /** The fingerprint of domains with this shape: the first 16 hex digits of its SHA-256. */
  public static String fingerprint(String shape) {
    try {
      var digest =
          MessageDigest.getInstance("SHA-256")
              .digest(("proptastic.domains/v1 " + shape).getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest, 0, 8);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  public Path dir() {
    return dir;
  }

  /**
   * One entry: its typed choices, its file's name (the hash), and the fingerprint of the domains it
   * was found under, empty in an entry from before fingerprints.
   */
  // Never compared or hashed, only carried from where it is made to where it is read: equality by
  // the arrays' identity, which the check warns of, is never asked.
  @SuppressWarnings("ArrayRecordComponent")
  public record Entry(String hash, long[] choices, long[] bounds, String domain) {
    /** Whether the property's domains have changed since this entry was found or last caught. */
    public boolean staleUnder(String fingerprint) {
      return !domain.equals(fingerprint);
    }
  }

  /**
   * Every entry, in shortlex order; none if the directory isn't there. Unreadable files are
   * skipped.
   */
  public List<Entry> entries() {
    if (!Files.isDirectory(dir)) {
      return List.of();
    }
    var out = new ArrayList<Entry>();
    try (var files = Files.list(dir)) {
      for (var file : files.filter(f -> f.getFileName().toString().endsWith(".txt")).toList()) {
        read(file).ifPresent(out::add);
      }
    } catch (IOException e) {
      return List.of();
    }
    out.sort(Comparator.comparing(Entry::choices, Corpus::shortlex).thenComparing(Entry::hash));
    return out;
  }

  private static Optional<Entry> read(Path file) {
    try {
      var lines = Files.readAllLines(file, StandardCharsets.UTF_8);
      var domain =
          lines.stream()
              .filter(line -> line.startsWith("domain="))
              .map(line -> line.substring(7).strip())
              .findFirst()
              .orElse("");
      for (var line : lines) {
        if (line.startsWith("choices=")) {
          var said = line.substring(8).strip();
          var parts = said.isEmpty() ? new String[0] : said.split(" ");
          var choices = new long[parts.length];
          var bounds = new long[parts.length];
          for (int i = 0; i < parts.length; i++) {
            var typed = parts[i].split("/", 2);
            choices[i] = Long.parseUnsignedLong(typed[0]);
            bounds[i] = typed.length == 2 ? Long.parseUnsignedLong(typed[1]) : -1L;
          }
          var name = file.getFileName().toString();
          return Optional.of(
              new Entry(name.substring(0, name.length() - 4), choices, bounds, domain));
        }
      }
    } catch (IOException | RuntimeException e) {
      // a half-written or foreign file: not an entry
    }
    return Optional.empty();
  }

  /** The choices as an entry writes them: {@code 1/1 124/255 0/1}. */
  public static String typed(long[] choices, long[] bounds) {
    return IntStream.range(0, choices.length)
        .mapToObj(i -> Long.toUnsignedString(choices[i]) + "/" + Long.toUnsignedString(bounds[i]))
        .collect(Collectors.joining(" "));
  }

  /** An entry's name: the first 16 hex digits of the SHA-256 of its {@code choices=} line. */
  public static String hash(long[] choices, long[] bounds) {
    try {
      var digest =
          MessageDigest.getInstance("SHA-256")
              .digest(("choices=" + typed(choices, bounds)).getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest, 0, 8);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  /**
   * Adds an input found under domains with {@code fingerprint}, unless it's there already with it:
   * written to a temporary file and moved into place, so a reader in another JVM never sees half an
   * entry. An entry that's there under another fingerprint (stale) is written again under this one:
   * it has earned its place under the domains as they are. Returns whether it was new or
   * re-stamped. A write that fails never fails the test.
   */
  public boolean add(long[] choices, long[] bounds, String input, String fingerprint) {
    var hash = hash(choices, bounds);
    var file = dir.resolve(hash + ".txt");
    if (Files.exists(file)) {
      var there = read(file);
      if (there.isEmpty() || !there.get().staleUnder(fingerprint)) {
        return false;
      }
    }
    try {
      Files.createDirectories(dir);
      var temp = Files.createTempFile(dir, hash, ".tmp");
      Files.writeString(
          temp,
          HEADER
              + "\nchoices="
              + typed(choices, bounds)
              + "\ndomain="
              + fingerprint
              + "\ninput="
              + input.replace("\n", "\\n")
              + "\n",
          StandardCharsets.UTF_8);
      Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      return true;
    } catch (IOException | RuntimeException e) {
      return false;
    }
  }

  /** Fewer choices first, then the smaller choice at the first place they differ. */
  static int shortlex(long[] a, long[] b) {
    if (a.length != b.length) {
      return Integer.compare(a.length, b.length);
    }
    return Arrays.compareUnsigned(a, b);
  }
}
