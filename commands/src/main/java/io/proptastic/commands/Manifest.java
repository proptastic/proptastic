package io.proptastic.commands;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The manifest, {@code properties.json} in proptastic's directory, {@code proptastic.manifest/v1}:
 * every property a run has started, in order of {@code id} (decision 29). It's how a command knows
 * which tests are properties, and where each {@code forAll} is. A field this doesn't know is
 * ignored, as within v1 the manifest only gains fields; one it needs and lacks refuses the file.
 *
 * @param edition which edition wrote it: {@code java}, {@code rust} or {@code swift}
 * @param properties its properties, in order of {@code id}
 */
public record Manifest(String edition, List<Manifest.Property> properties) {
  /** The manifest's file, in proptastic's directory. */
  public static final String FILE = io.proptastic.core.Manifest.FILE;

  /** The schema the manifest names, which this reads. */
  public static final String SCHEMA = io.proptastic.core.Manifest.SCHEMA;

  private static final Set<String> EDITIONS = Set.of("java", "rust", "swift");
  private static final Set<String> SEEDED = Set.of("chain", "setting", "random");
  private static final Set<String> PROFILES = Set.of("local", "pr", "nightly");

  /** Where a property's {@code forAll} is: its file under its source root, and the line. */
  public record At(String path, long line) {
    @Override
    public String toString() {
      return path + ":" + line;
    }
  }

  /**
   * One property, as its newest run recorded it.
   *
   * @param id its exact id, {@code com.example.SortTest#sortKeepsSize()}
   * @param className the test's class, as the manifest's {@code class} names it
   * @param method the test's name, as a failure's header prints it
   * @param key its corpus key
   * @param domains the domains' shape, whose fingerprint marks corpus entries stale
   * @param seed this run's seed, {@code 0x} and hex digits
   * @param seeded where the seed came from: {@code chain}, {@code setting} or {@code random}
   * @param tries the tries the run allows
   * @param profile the profile it ran under
   * @param at where its {@code forAll} is, when the edition can tell
   * @param task the build's task that ran it, {@code test}, when the library said (decision 75)
   * @param displayName the name the test's framework shows, when the code gives one (decision 180)
   */
  public record Property(
      String id,
      String className,
      String method,
      String key,
      String domains,
      String seed,
      String seeded,
      long tries,
      String profile,
      Optional<At> at,
      Optional<String> task,
      Optional<String> displayName) {}

  /** The property whose exact id is {@code id}. */
  public Optional<Property> property(String id) {
    return properties.stream().filter(property -> property.id().equals(id)).findFirst();
  }

  /** The manifest in proptastic's directory {@code dir}; none before the first run. */
  public static Optional<Manifest> read(Path dir) {
    var file = dir.resolve(FILE);
    String text;
    try {
      text = Files.readString(file, StandardCharsets.UTF_8);
    } catch (NoSuchFileException e) {
      return Optional.empty();
    } catch (IOException e) {
      throw Failure.unreadable(file, String.valueOf(e.getMessage()));
    }
    try {
      return Optional.of(parse(text));
    } catch (IllegalArgumentException e) {
      throw Failure.unreadable(file, String.valueOf(e.getMessage()));
    }
  }

  /** A manifest's text; throws {@link IllegalArgumentException} saying what's wrong with it. */
  public static Manifest parse(String text) {
    String schema;
    Manifest manifest;
    try {
      var fields = Fields.read(text);
      schema = fields.needed("schema");
      var properties = fields.objects("properties").stream().map(Manifest::property).toList();
      manifest = new Manifest(fields.oneOf("edition", EDITIONS), properties);
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException(
          "isn't a manifest proptastic can read: " + e.getMessage(), e);
    }
    if (!schema.equals(SCHEMA)) {
      throw new IllegalArgumentException(
          "is a " + schema + " manifest, and this proptastic reads " + SCHEMA);
    }
    return manifest;
  }

  private static Property property(Fields fields) {
    fields.needed("signature");
    var at = fields.object("at").map(place -> new At(place.needed("path"), place.whole("line")));
    return new Property(
        fields.needed("id"),
        fields.needed("class"),
        fields.needed("method"),
        fields.needed("key"),
        fields.needed("domains"),
        fields.needed("seed"),
        fields.oneOf("seeded", SEEDED),
        fields.whole("tries"),
        fields.oneOf("profile", PROFILES),
        at,
        fields.text("task"),
        fields.text("displayName"));
  }
}
