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
 * The C# tabs show proptastic-dotnet's docs project, never a copy typed in: {@code <CSharpSnippet
 * name="quickstart-property" />} is code its tests compile and run, and {@code <CSharpOutput
 * name="quickstart/first" />} what {@code dotnet test} printed for a property there, both from
 * {@code docs/src/data/csharp/csharp.json}, its export at the commit {@code pin.json} names
 * (scripts/pin-csharp.sh). The copy must be the file the pin names, and every name a page uses must
 * be in it, so a page can't show C# the pinned project doesn't hold.
 */
class CSharpEditionTest {
  private static final JsonMapper JSON = JsonMapper.builder().build();

  /**
   * {@code <CSharpSnippet name="a, b"}, or {@code <FSharpSnippet …}: the snippets a page shows, F#'s
   * from the same docs project's export as C#'s.
   */
  private static final Pattern SNIPPET =
      Pattern.compile("<[CF]SharpSnippet\\s+name=\"(?<names>[^\"]+)\"");

  /** Between the names a block joins. */
  private static final Pattern NAMES = Pattern.compile(",\\s*");

  /** {@code <CSharpOutput name="quickstart/first"}: a capture a page shows. */
  private static final Pattern OUTPUT =
      Pattern.compile("<CSharpOutput\\s+name=\"(?<name>[^\"]+)\"");

  /** A fenced C# block a page writes by hand, which no test compiles. */
  private static final Pattern FENCED = Pattern.compile("(?m)^\\s*```(csharp|fsharp)\\b");

  @Test
  void theCopyIsTheFileThePinNames() throws IOException, NoSuchAlgorithmException {
    var pin = JSON.readTree(Files.readString(csharp().resolve("pin.json")));
    var copy = Files.readAllBytes(csharp().resolve("csharp.json"));
    var sum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(copy));
    assertThat(sum)
        .as("docs/src/data/csharp/csharp.json isn't the file pin.json names: scripts/pin-csharp.sh")
        .isEqualTo(pin.get("sha256").asString());
  }

  @Test
  void everyNameAPageUsesIsPinned() throws IOException {
    JsonNode copy = JSON.readTree(Files.readString(csharp().resolve("csharp.json")));
    var missing = new ArrayList<String>();
    var used = 0;
    for (var page : pages()) {
      used += check(page, copy, missing);
    }
    assertThat(used).as("C# snippets and captures the pages show").isPositive();
    assertThat(missing).as("names the pinned C# docs don't have: scripts/pin-csharp.sh").isEmpty();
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

  /** C# is only ever shown from the docs project, where it compiles and runs. */
  @Test
  void noPageWritesCSharpByHand() throws IOException {
    var written = new ArrayList<String>();
    for (var page : pages()) {
      if (FENCED.matcher(Files.readString(page)).find()) {
        written.add(page.getFileName().toString());
      }
    }
    assertThat(written).as("pages with a ```csharp block: use <CSharpSnippet>").isEmpty();
  }

  private static List<Path> pages() throws IOException {
    try (Stream<Path> files = Files.walk(setting("docs.dir"))) {
      return files.filter(file -> file.toString().endsWith(".mdx")).sorted().toList();
    }
  }

  private static Path csharp() {
    return setting("docs.csharp");
  }

  private static Path setting(String key) {
    return Path.of(Objects.requireNonNull(System.getProperty(key), key + " isn't set"));
  }
}
