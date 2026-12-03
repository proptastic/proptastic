package docs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * proptastic's version is said in one place, the build. A page writes it as {@code release} from
 * docs/src/components/versions.ts, which reads the build; the samples, whose files the pages show
 * as snippets, and the README, which Markdown can't fill in, type it, and must type the build's.
 */
class VersionsTest {
  /** A coordinate of one of proptastic's artifacts, as Gradle or Maven writes it, or its version. */
  private static final Pattern COORDINATE =
      Pattern.compile(
          "io\\.proptastic:(?<gradleArtifact>proptastic[\\w-]*):(?<gradleVersion>[\\w.-]+)"
              + "|<groupId>io\\.proptastic</groupId>\\s*"
              + "<artifactId>(?<mavenArtifact>proptastic[\\w-]*)</artifactId>\\s*"
              + "<version>(?<mavenVersion>[^<$][^<]*)</version>"
              + "|<proptastic\\.version>(?<mavenProperty>[^<]+)</proptastic\\.version>");

  /** A block a page holds to the code, which shows a sample's file as it is. */
  private static final Pattern HELD =
      Pattern.compile(
          "\\{/\\* (?<kind>snippet|output|passes|throws|capture): [^*]+ \\*/}\\n"
              + "(?<fence>[ \\t]*```).*?\\n\\k<fence>",
          Pattern.DOTALL);

  private final String version = setting("proptastic.version");
  private final Path root = Path.of(setting("docs.root"));

  @Test
  void noPageTypesAVersionOfItsOwn() throws IOException {
    var typed = new ArrayList<String>();
    for (var page : files(Path.of(setting("docs.dir")), ".mdx")) {
      var handWritten = HELD.matcher(Files.readString(page)).replaceAll("");
      var coordinate = COORDINATE.matcher(handWritten);
      while (coordinate.find()) {
        typed.add(page.getFileName() + ": " + coordinate.group());
      }
    }
    assertEquals(
        List.of(),
        typed,
        "a version typed on a page: write {release}, from components/versions.ts, instead");
  }

  @Test
  void theSamplesAndTheReadmeTypeTheBuildsVersion() throws IOException {
    var others = new ArrayList<String>();
    int seen = 0;
    for (var file : typing()) {
      var coordinate = COORDINATE.matcher(Files.readString(file));
      while (coordinate.find()) {
        var typed =
            Stream.of("gradleVersion", "mavenVersion", "mavenProperty")
                .map(coordinate::group)
                .filter(Objects::nonNull)
                .findFirst()
                .orElseThrow();
        seen++;
        if (!typed.equals(version)) {
          others.add(root.relativize(file) + ": " + coordinate.group());
        }
      }
    }
    assertFalse(seen == 0, "no sample names proptastic's coordinates");
    assertEquals(List.of(), others, "a version other than the build's " + version);
  }

  /** The files that type the version: the README, and each sample's build. */
  private List<Path> typing() throws IOException {
    var files = new ArrayList<Path>();
    files.add(root.resolve("README.md"));
    for (var samples : List.of("sample", "sample-maven", "sample-frameworks")) {
      files.addAll(files(root.resolve(samples), "build.gradle.kts"));
      files.addAll(files(root.resolve(samples), "pom.xml"));
    }
    return files;
  }

  /** The files under {@code dir} whose names end with {@code suffix}, but none a build wrote. */
  private static List<Path> files(Path dir, String suffix) throws IOException {
    try (Stream<Path> paths = Files.walk(dir)) {
      return paths
          .filter(path -> path.getFileName().toString().endsWith(suffix))
          .filter(path -> !path.toString().matches(".*/(build|target|\\.gradle)/.*"))
          .sorted()
          .toList();
    }
  }

  private static String setting(String key) {
    return Objects.requireNonNull(System.getProperty(key), key + " isn't set");
  }
}
