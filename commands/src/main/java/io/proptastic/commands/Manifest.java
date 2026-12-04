package io.proptastic.commands;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The manifest, {@code properties.json} in proptastic's directory: every property a run started,
 * {@code proptastic.manifest/v1}. A field this doesn't know is ignored, as within v1 the manifest
 * only gains fields.
 */
public final class Manifest {
  private Manifest() {}

  public static final String FILE = io.proptastic.core.Manifest.FILE;

  /** Where a property's {@code forAll} is: its file under its source root, and the line. */
  public record At(String path, long line) {
    @Override
    public String toString() {
      return path + ":" + line;
    }
  }

  /** One property, as the manifest records it. */
  public record Property(
      String id,
      String className,
      String method,
      String key,
      String domains,
      String seed,
      String seeded,
      Optional<At> at,
      Optional<String> task) {

    /**
     * The name a failure's header gives it: its class's own name and its method, {@code
     * SortTest#sortKeepsSize}.
     */
    public String header() {
      var simple = className.substring(Math.max(className.lastIndexOf('.'), className.lastIndexOf('$')) + 1);
      return simple + "#" + method;
    }

    /** {@code Class.method}, as Gradle's {@code --tests} and Maven's {@code -Dtest} name it. */
    public String test(char between) {
      return className.replace('$', '.') + between + method;
    }
  }

  /** The properties the manifest in {@code dir} has; none when there's no manifest. */
  public static List<Property> read(Path dir) {
    var file = dir.resolve(FILE);
    String text;
    try {
      text = Files.readString(file, StandardCharsets.UTF_8);
    } catch (NoSuchFileException e) {
      return List.of();
    } catch (IOException e) {
      throw Failure.Code.DISK.with("couldn't read the manifest " + file + ": " + e.getMessage());
    }
    try {
      return parse(text);
    } catch (IllegalArgumentException e) {
      throw Failure.Code.DISK.with(
          "couldn't read the manifest " + file + ": it isn't a manifest proptastic can read: "
              + e.getMessage());
    }
  }

  static List<Property> parse(String text) {
    var manifest = Fields.read(text);
    var schema = manifest.needed("schema");
    if (!schema.equals(io.proptastic.core.Manifest.SCHEMA)) {
      throw new IllegalArgumentException(
          "it's a " + schema + " manifest, and this reads " + io.proptastic.core.Manifest.SCHEMA);
    }
    var properties = new ArrayList<Property>();
    for (var property : manifest.objects("properties")) {
      properties.add(property(property));
    }
    return properties;
  }

  private static Property property(Fields fields) {
    var at =
        fields
            .object("at")
            .map(place -> new At(place.needed("path"), place.count("line")));
    return new Property(
        fields.needed("id"),
        fields.needed("class"),
        fields.needed("method"),
        fields.needed("key"),
        fields.needed("domains"),
        fields.needed("seed"),
        fields.needed("seeded"),
        at,
        fields.text("task"));
  }
}
