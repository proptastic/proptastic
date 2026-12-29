package io.proptastic.core;

import io.proptastic.Internal;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * The properties a run found, for a tool to read: {@code <dir>/properties.json}, where {@code dir}
 * is {@code PROPTASTIC_DIR}. No host can tell a property from a plain test by looking at it, so
 * each {@code check} records its own, as it starts:
 *
 * <pre>
 * {"schema":"proptastic.manifest/v1","edition":"java","properties":[
 * {"id":"com.example.ListsProperties#reversesTwice()","class":"com.example.ListsProperties",…},
 * ]}
 * </pre>
 *
 * One property a line, in order of {@code id}, each replacing the line its {@code id} had: so the
 * file is every property any run since the build directory was made has started, the newest run of
 * each. Test JVMs running at once take turns, under a lock on {@code properties.lock}. {@code
 * PROPTASTIC_EVENTS=false}, as on a mutant's run, writes nothing. A write that fails never fails
 * the test.
 */
@Internal
public final class Manifest {
  private Manifest() {}

  /** The schema the manifest names, so a reader knows which shape it reads. */
  public static final String SCHEMA = "proptastic.manifest/v1";

  /** The manifest's file, in the run's directory. */
  public static final String FILE = "properties.json";

  /** The fields of a property's line, in order: the contract lists the same. */
  public static final List<String> FIELDS =
      List.of(
          "id",
          "class",
          "method",
          "signature",
          "key",
          "domains",
          "seed",
          "seeded",
          "tries",
          "budget",
          "profile",
          "at",
          "task",
          "displayName");

  /** A line this file wrote: its id is the JSON string that opens it. */
  private static final Pattern LINE =
      Pattern.compile("^\\{\"id\":(?<id>\"(?:[^\"\\\\]|\\\\.)*\"),.*\\}$");

  private static final Object TURN = new Object();

  /**
   * What this JVM wrote last, held under {@link #TURN}. A suite's properties each record
   * themselves, so reading the manifest for each one costs more with every property the suite has:
   * while the file still says what was written last, its lines are known without reading them.
   */
  private static Optional<Written> last = Optional.empty();

  /** A manifest's text as it was written, and its lines by their quoted {@code id}. */
  record Written(String text, SortedMap<String, String> lines) {}

  /** Records {@code property}, its fields in {@link #FIELDS}' order, under {@code dir}. */
  public static void record(Path dir, Map<String, Object> property) {
    if (!Events.on()) {
      return;
    }
    var line = Events.json(property);
    var id = Events.json(String.valueOf(property.get("id")));
    // one thread of this JVM at a time, then one JVM at a time
    synchronized (TURN) {
      try {
        Files.createDirectories(dir);
        try (var lock =
            FileChannel.open(
                dir.resolve("properties.lock"),
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE)) {
          var held = lock.lock();
          try {
            write(dir, id, line);
          } finally {
            held.release();
          }
        }
      } catch (IOException | RuntimeException e) {
        // a tool's convenience never fails a test
      }
    }
  }

  private static void write(Path dir, String id, String line) throws IOException {
    var file = dir.resolve(FILE);
    var found = Files.exists(file) ? Files.readString(file, StandardCharsets.UTF_8) : "";
    var lines = known(last, found);
    last = Optional.empty();
    lines.put(id, line);
    var text =
        Plain.format(
            "{\"schema\":\"%s\",\"edition\":\"java\",\"properties\":[\n%s\n]}\n",
            SCHEMA, String.join(",\n", lines.values()));
    var temp = Files.createTempFile(dir, "properties", ".tmp");
    Files.writeString(temp, text, StandardCharsets.UTF_8);
    Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    last = Optional.of(new Written(text, lines));
  }

  /**
   * The lines of the manifest {@code found}: those written {@code last}, while it's what {@code
   * found} still says, else read from it.
   */
  static SortedMap<String, String> known(Optional<Written> last, String found) {
    return last.filter(written -> written.text().equals(found))
        .map(Written::lines)
        .orElseGet(() -> read(found));
  }

  private static SortedMap<String, String> read(String text) {
    var lines = new TreeMap<String, String>();
    for (var kept : text.lines().toList()) {
      var said = LINE.matcher(kept.endsWith(",") ? kept.substring(0, kept.length() - 1) : kept);
      if (said.matches()) {
        lines.put(said.group("id"), said.group());
      }
    }
    return lines;
  }
}
