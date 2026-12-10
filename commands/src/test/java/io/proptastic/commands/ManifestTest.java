package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** proptastic-rs's manifest tests, and its fixture of a manifest that names each task. */
class ManifestTest {
  private static final String ONE =
      """
      {"schema":"proptastic.manifest/v1","edition":"rust","properties":[
      {"id":"sort::keeps_size","class":"sort","method":"keeps_size","signature":"keeps_size",\
      "key":"id.size","domains":"vecs(u8)","seed":"0x1","seeded":"chain","tries":0,"budget":"2s",\
      "profile":"nightly","at":null,"later":true}
      ]}\
      """;

  @Test
  void aManifestIsReadWithItsProperties() {
    var manifest = Manifest.parse(ONE);
    assertThat(manifest.edition()).isEqualTo("rust");
    var property = manifest.property("sort::keeps_size").orElseThrow();
    assertThat(property.seeded()).isEqualTo("chain");
    assertThat(property.profile()).isEqualTo("nightly");
    assertThat(property.at()).isEmpty();
    assertThat(property.task()).isEmpty();
    assertThat(manifest.property("sort::other")).isEmpty();
  }

  @Test
  void anotherMajorVersionOrABrokenFileIsSaid() {
    assertThatThrownBy(() -> Manifest.parse(ONE.replace("manifest/v1", "manifest/v2")))
        .hasMessage(
            "is a proptastic.manifest/v2 manifest, and this proptastic reads"
                + " proptastic.manifest/v1");
    assertThatThrownBy(() -> Manifest.parse("{"))
        .hasMessageStartingWith("isn't a manifest proptastic can read: ");
    assertThatThrownBy(() -> Manifest.parse(ONE.replace("\"chain\"", "\"guessed\"")))
        .hasMessageStartingWith("isn't a manifest proptastic can read: ");
    assertThatThrownBy(() -> Manifest.parse(ONE.replace("\"tries\":0,", "")))
        .hasMessageStartingWith("isn't a manifest proptastic can read: ");
  }

  @Test
  void noManifestIsNoneAndABrokenOneNamesItsFile(@TempDir Path dir) throws Exception {
    assertThat(Manifest.read(dir)).isEmpty();
    Files.writeString(dir.resolve(Manifest.FILE), "[]");
    assertThatThrownBy(() -> Manifest.read(dir))
        .isInstanceOf(Failure.class)
        .hasMessageStartingWith("couldn't read " + dir.resolve(Manifest.FILE) + ": ")
        .extracting(failure -> ((Failure) failure).code())
        .isEqualTo(Failure.Code.DISK);
  }

  @Test
  void aManifestWithTheTaskSaysWhichTaskRanEachProperty() {
    var manifest = Manifest.read(Fixtures.dir("gradle")).orElseThrow();
    assertThat(manifest.properties().get(0).task()).contains("docsTest");
    assertThat(manifest.properties().get(0).at())
        .contains(new Manifest.At("core/DocsProperties.java", 10));
    assertThat(manifest.properties().get(0).at().orElseThrow())
        .hasToString("core/DocsProperties.java:10");
  }
}
