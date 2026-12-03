package io.proptastic.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The races' failures as the guide shows them: each in {@code agent/captures/<name>.txt}, which a
 * run must print exactly. {@code -Pcaptures.write=true} writes them from the run; read the diff.
 */
final class Captures {
  private Captures() {}

  static void check(String name, String said) throws IOException {
    var file = Path.of(System.getProperty("captures.dir"), name + ".txt");
    if (Boolean.getBoolean("captures.write")) {
      Files.createDirectories(file.getParent());
      Files.writeString(file, said + "\n");
      return;
    }
    assertEquals(Files.readString(file), said + "\n", "agent/captures/" + name + ".txt");
  }
}
