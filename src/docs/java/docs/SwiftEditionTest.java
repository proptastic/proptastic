package docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The Swift tabs show proptastic-swift's docs package, never a copy typed in: {@code <SwiftSnippet
 * name="quickstart-property" />} is code its tests compile and run, on Linux and on a Mac, and
 * {@code <SwiftOutput name="quickstart/first" />} what a property printed there, both from {@code
 * docs/src/data/swift/swift.json}, its export at the commit {@code pin.json} names
 * (scripts/pin-swift.sh). The copy must be the file the pin names, and every name a page uses must
 * be in it, so a page can't show Swift the pinned package doesn't hold.
 */
class SwiftEditionTest {
  private static final JsonMapper JSON = JsonMapper.builder().build();

  /** {@code <SwiftSnippet name="a, b"}: the snippets a page shows. */
  private static final Pattern SNIPPET =
      Pattern.compile("<SwiftSnippet\\s+name=\"(?<names>[^\"]+)\"");

  /** Between the names a block joins. */
  private static final Pattern NAMES = Pattern.compile(",\\s*");

  /** {@code <SwiftOutput name="quickstart/first"}: a capture a page shows. */
  private static final Pattern OUTPUT = Pattern.compile("<SwiftOutput\\s+name=\"(?<name>[^\"]+)\"");

  /** A fenced Swift block a page writes by hand, which no test compiles. */
  private static final Pattern FENCED = Pattern.compile("(?m)^\\s*```swift\\b");

  @Test
  void theCopyIsTheFileThePinNames() throws IOException, NoSuchAlgorithmException {
    var pin = JSON.readTree(Files.readString(swift().resolve("pin.json")));
    var copy = Files.readAllBytes(swift().resolve("swift.json"));
    var sum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(copy));
    assertThat(sum)
        .as("docs/src/data/swift/swift.json isn't the file pin.json names: scripts/pin-swift.sh")
        .isEqualTo(pin.get("sha256").asString());
  }

  @Test
  void everyNameAPageUsesIsPinned() throws IOException {
    JsonNode copy = JSON.readTree(Files.readString(swift().resolve("swift.json")));
    var missing = new ArrayList<String>();
    var used = 0;
    for (var page : pages()) {
      used += check(page, copy, missing);
    }
    assertThat(used).as("Swift snippets and captures the pages show").isPositive();
    assertThat(missing)
        .as("names the pinned Swift docs don't have: scripts/pin-swift.sh")
        .isEmpty();
  }

  /** Adds each name {@code page} shows that {@code copy} hasn't got to {@code missing}: how many. */
  private static int check(Path page, JsonNode copy, List<String> missing) throws IOException {
    var text = Files.readString(page);
    var used = 0;
    var snippets = SNIPPET.matcher(text);
    while (snippets.find()) {
      for (var name : NAMES.splitAsStream(snippets.group("names")).toList()) {
        used++;
        if (!copy.get("snippets").has(name)) {
          missing.add(page.getFileName() + ": snippet " + name);
        }
      }
    }
    var outputs = OUTPUT.matcher(text);
    while (outputs.find()) {
      used++;
      if (!copy.get("outputs").has(outputs.group("name"))) {
        missing.add(page.getFileName() + ": capture " + outputs.group("name"));
      }
    }
    return used;
  }

  /** Swift is only ever shown from the docs package, where it compiles and runs. */
  @Test
  void noPageWritesSwiftByHand() throws IOException {
    var written = new ArrayList<String>();
    for (var page : pages()) {
      if (FENCED.matcher(Files.readString(page)).find()) {
        written.add(page.getFileName().toString());
      }
    }
    assertThat(written).as("pages with a ```swift block: use <SwiftSnippet>").isEmpty();
  }

  private static List<Path> pages() throws IOException {
    try (Stream<Path> files = Files.walk(setting("docs.dir"))) {
      return files.filter(file -> file.toString().endsWith(".mdx")).sorted().toList();
    }
  }

  private static Path swift() {
    return setting("docs.swift");
  }

  private static Path setting(String key) {
    return Path.of(Objects.requireNonNull(System.getProperty(key), key + " isn't set"));
  }
}
