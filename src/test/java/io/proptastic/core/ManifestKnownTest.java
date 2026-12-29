package io.proptastic.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The manifest is read again only where the file no longer says what this JVM wrote last. */
class ManifestKnownTest {
  private static final String FOUND =
      "{\"id\":\"found\",\"tries\":1},\n{\"id\":\"other\",\"tries\":2}\n";

  private static Optional<Manifest.Written> last(String text) {
    return Optional.of(new Manifest.Written(text, new TreeMap<>(Map.of("\"kept\"", "a line"))));
  }

  @Test
  void whatWasWrittenLastIsKnownWhileTheFileSaysIt() {
    assertThat(Manifest.known(last(FOUND), FOUND)).containsOnlyKeys("\"kept\"");
  }

  @Test
  void aFileThatSaysOtherwiseIsRead() {
    var read =
        Map.of(
            "\"found\"",
            "{\"id\":\"found\",\"tries\":1}",
            "\"other\"",
            "{\"id\":\"other\",\"tries\":2}");
    assertThat(Manifest.known(last("as it was"), FOUND)).containsExactlyInAnyOrderEntriesOf(read);
    assertThat(Manifest.known(Optional.empty(), FOUND)).containsExactlyInAnyOrderEntriesOf(read);
  }

  @Test
  void aPropertyAnotherProcessRecordsBetweenTwoIsKept(@TempDir Path dir) throws Exception {
    Manifest.record(dir, property("b"));
    var file = dir.resolve(Manifest.FILE);
    Files.writeString(file, Files.readString(file).replace("\"b\"", "\"c\""));
    Manifest.record(dir, property("a"));
    assertThat(Files.readString(file))
        .contains("{\"id\":\"a\",\"tries\":1},\n{\"id\":\"c\",\"tries\":1}\n");
  }

  private static Map<String, Object> property(String id) {
    var fields = new LinkedHashMap<String, Object>();
    fields.put("id", id);
    fields.put("tries", 1);
    return fields;
  }
}
