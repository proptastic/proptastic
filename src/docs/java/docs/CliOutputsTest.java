package docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * The CLI's captures the docs show, {@code <CliOutput name="example/list" />}, are its own docs'
 * at the commit {@code docs/src/data/cli/pin.json} names, where proptastic-rs's tests hold each to
 * a real run: each copy in {@code docs/src/data/cli/docs} is the file the pin names, the captures
 * in the copies are exactly the ones the pin lists, and every capture a page shows is one of them.
 * So a page can't show a capture the pinned CLI doesn't have, and a pin that dropped one would fail
 * here, as scripts/pin-cli.sh refuses to write one.
 */
class CliOutputsTest {
  private static final JsonMapper JSON = JsonMapper.builder().build();

  /** {@code <!-- output: list -->}: a capture in one of the CLI's docs' pages. */
  private static final Pattern CAPTURE = Pattern.compile("(?m)^<!-- output: (?<name>\\S+) -->$");

  /** {@code --rev 6338544…}: the commit a workflow installs the command at. */
  private static final Pattern REV = Pattern.compile("--rev (?<commit>[0-9a-f]{40})");

  /** {@code <CliOutput name="example/list"}: a capture a page shows. */
  private static final Pattern SHOWN = Pattern.compile("<CliOutput\\s+name=\"(?<name>[^\"]+)\"");

  @Test
  void eachCopyIsTheFileThePinNames() throws IOException, NoSuchAlgorithmException {
    var pin = JSON.readTree(Files.readString(cli().resolve("pin.json")));
    var files = pin.get("files");
    assertThat(files.size()).as("pinned pages").isPositive();
    for (var file : files) {
      var path = file.get("path").asString();
      var copy = Files.readAllBytes(cli().resolve(path));
      var sum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(copy));
      assertThat(sum)
          .as("docs/src/data/cli/%s isn't the file pin.json names: scripts/pin-cli.sh", path)
          .isEqualTo(file.get("sha256").asString());
    }
  }

  @Test
  void theCapturesAreTheOnesThePinLists() throws IOException {
    var pin = JSON.readTree(Files.readString(cli().resolve("pin.json")));
    var listed = new ArrayList<String>();
    pin.get("captures").forEach(name -> listed.add(name.asString()));
    assertThat(inTheCopies()).containsExactlyElementsOf(listed);
  }

  @Test
  void everyCaptureAPageShowsIsPinned() throws IOException {
    var pinned = inTheCopies();
    var missing = new ArrayList<String>();
    for (var page : pages()) {
      var shown = SHOWN.matcher(Files.readString(page));
      while (shown.find()) {
        if (!pinned.contains(shown.group("name"))) {
          missing.add(page.getFileName() + ": " + shown.group("name"));
        }
      }
    }
    assertThat(missing).as("captures the pinned CLI's docs don't have").isEmpty();
  }

  /**
   * Each CI file the docs show installs the command at the commit the pin names, so a workflow
   * runs the command whose outputs and options the pages show: moving the pin moves them too.
   */
  @Test
  void theWorkflowsInstallThePinnedCommand() throws IOException {
    var commit =
        JSON.readTree(Files.readString(cli().resolve("pin.json"))).get("commit").asString();
    var installs = new ArrayList<String>();
    try (Stream<Path> files = Files.list(setting("docs.root").resolve("sample-frameworks/ci"))) {
      for (var file : files.sorted().toList()) {
        var rev = REV.matcher(Files.readString(file));
        while (rev.find()) {
          installs.add(file.getFileName() + " " + rev.group("commit"));
          assertThat(rev.group("commit")).as(file.getFileName().toString()).isEqualTo(commit);
        }
      }
    }
    assertThat(installs).as("workflows that install the command").isNotEmpty();
  }

  /** Every capture in the pinned copies, {@code page/name}, in the pin's order of pages. */
  private static List<String> inTheCopies() throws IOException {
    var pin = JSON.readTree(Files.readString(cli().resolve("pin.json")));
    var found = new LinkedHashSet<String>();
    for (var file : pin.get("files")) {
      var path = Path.of(file.get("path").asString());
      var page = path.getFileName().toString().replaceFirst("\\.md$", "");
      var capture = CAPTURE.matcher(Files.readString(cli().resolve(path)));
      while (capture.find()) {
        found.add(page + "/" + capture.group("name"));
      }
    }
    return List.copyOf(found);
  }

  private static List<Path> pages() throws IOException {
    try (Stream<Path> files = Files.walk(setting("docs.dir"))) {
      return files.filter(file -> file.toString().endsWith(".mdx")).sorted().toList();
    }
  }

  private static Path cli() {
    return setting("docs.cli");
  }

  private static Path setting(String key) {
    return Path.of(Objects.requireNonNull(System.getProperty(key), key + " isn't set"));
  }
}
