package docs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.Settings;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The files a run leaves, as the pages show them: docs/src/data/run/ holds what the bank's failing
 * property wrote, its counterexample, its event, the manifest and its corpus entry, and each is
 * held to what it writes now. {@code -Pdocs.write=true} writes them again. An event's run id, start
 * and duration differ every run, so they're kept as the file has them; the rest is held exactly.
 */
class RunFilesTest {
  /** The bank's property, with the seed its page shows. */
  private static final String PROPERTY = "bank.BankAccountTest";

  private static final String METHOD = "aTransferWithAFeeKeepsTheTotal";
  private static final String SEED = "0x4f1c2a9e7b3d5f60";

  /**
   * The name of the property's every file and folder (decision 90), as the pages show it: its
   * counterexample's file, its event's and its corpus's folder.
   */
  private static final String NAMED =
      "bank.BankAccountTest_aTransferWithAFeeKeepsTheTotal__-64373114";

  /** What differs from run to run in an event, so is kept as the shown file has it. */
  private static final List<String> EACH_RUN = List.of("run", "started", "durationMs");

  @TempDir Path dir;

  @BeforeEach
  void aRunThatKeepsWhatItFinds() {
    System.setProperty(Settings.DIR, dir.resolve("build").toString());
    System.setProperty(Settings.CORPUS, dir.resolve("corpus").toString());
    System.setProperty(Settings.RECORD, "true");
    System.setProperty(Settings.REPLAY, "true");
    System.setProperty(Settings.SEED, SEED);
  }

  @AfterEach
  void asBefore() {
    for (var key :
        List.of(Settings.DIR, Settings.CORPUS, Settings.RECORD, Settings.REPLAY, Settings.SEED)) {
      System.clearProperty(key);
    }
  }

  @Test
  void theFilesShownAreWhatARunWrites() throws IOException, ReflectiveOperationException {
    fails(PROPERTY, METHOD);
    var build = dir.resolve("build");
    var saved = only(build.resolve("counterexamples"));
    assertEquals(NAMED + ".txt", saved.getFileName().toString(), "the file the pages' titles name");
    held("counterexample.txt", Files.readString(saved));
    var corpus = dir.resolve("corpus");
    var entry = entry(corpus);
    assertEquals(NAMED, corpus.relativize(entry).getName(0).toString(), "the corpus's folder");
    held("corpus-entry.txt", Files.readString(entry));
    held("properties.json", laidOut(Files.readString(build.resolve("properties.json"))));
    var events = only(build.resolve("events"));
    assertEquals(
        NAMED + ".json", events.getFileName().toString(), "the file the pages' titles name");
    held("event.json", laidOut(keptFromTheShown(Files.readString(events))));
  }

  /**
   * Domains and choices shows the choices behind a drawn value: what a property's failure saved,
   * with seed {@code 0x5eed}, the seed its failure on the page names.
   */
  @Test
  void theChoicesShownAreWhatARunSaves() throws IOException, ReflectiveOperationException {
    System.setProperty(Settings.SEED, "0x5eed");
    fails("concepts.ChoicesTest", "digitsAddUpToUnderTen");
    var saved = only(dir.resolve("build").resolve("counterexamples"));
    held("choices.txt", Files.readString(saved));
  }

  /** Runs the test {@code type}'s {@code method}, which must fail. */
  private static void fails(String type, String method) throws ReflectiveOperationException {
    var test = Class.forName(type).getDeclaredConstructor();
    test.setAccessible(true);
    var property = Class.forName(type).getDeclaredMethod(method);
    property.setAccessible(true);
    var instance = test.newInstance();
    assertThrows(InvocationTargetException.class, () -> property.invoke(instance));
  }

  /** {@code event}, its run id, start and duration those of the file shown, if there is one. */
  private static String keptFromTheShown(String event) throws IOException {
    var shown = shown("event.json");
    var fresh = (ObjectNode) JsonMapper.shared().readTree(event);
    if (Files.exists(shown)) {
      var before = JsonMapper.shared().readTree(Files.readString(shown));
      for (var key : EACH_RUN) {
        fresh.set(key, before.get(key));
      }
    }
    return fresh.toString();
  }

  /** JSON laid out over lines, two spaces in, as a page shows it; a reader's own task's name. */
  private static String laidOut(String json) {
    JsonNode node = JsonMapper.shared().readTree(json);
    return JsonMapper.shared()
            .writerWithDefaultPrettyPrinter()
            .writeValueAsString(node)
            .replace(" ./gradlew docsTest --tests ", " ./gradlew test --tests ")
            .replace("\"task\" : \"docsTest\"", "\"task\" : \"test\"")
        + "\n";
  }

  /** The one file in {@code dir}. */
  private static Path only(Path dir) throws IOException {
    try (Stream<Path> files = Files.list(dir)) {
      var found = files.toList();
      assertEquals(1, found.size(), "files in " + dir);
      return found.get(0);
    }
  }

  /** The corpus's one entry: a file that isn't the directory's property.txt. */
  private static Path entry(Path corpus) throws IOException {
    try (Stream<Path> files = Files.walk(corpus)) {
      var entries =
          files
              .filter(Files::isRegularFile)
              .filter(file -> !file.getFileName().toString().equals("property.txt"))
              .toList();
      assertEquals(1, entries.size(), "entries in " + corpus);
      return entries.get(0);
    }
  }

  /** The file docs/src/data/run/{@code name} is {@code written}, or with docs.write becomes it. */
  private static void held(String name, String written) throws IOException {
    var file = shown(name);
    if (Boolean.getBoolean("docs.write")) {
      Files.createDirectories(file.getParent());
      Files.writeString(file, written);
    }
    assertEquals(Files.readString(file), written, "docs/src/data/run/" + name);
  }

  private static Path shown(String name) {
    return Path.of(Objects.requireNonNull(System.getProperty("docs.data"), "docs.data isn't set"))
        .resolve("run")
        .resolve(name);
  }
}
