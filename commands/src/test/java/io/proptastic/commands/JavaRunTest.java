package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.Store;
import java.nio.file.Path;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

/**
 * What the Java library left after one run, read as the CLI reads it, proptastic-rs's {@code
 * tests/java.rs} over the same files: one property passes, one passes on its examples alone, one
 * fails on a pinned example, and two find a counterexample, one keeping its corpus under its own
 * {@code .id}.
 */
class JavaRunTest {
  private static final String SMALL = "com.example.SortProperties#smallNumbersOnly()";
  private static final String OWN_ID = "com.example.SortProperties#keptUnderItsOwnId()";

  private static Path dir() {
    return Fixtures.dir("java/proptastic");
  }

  @Test
  void theManifestNamesEachPropertyAndWhereItsForAllIs() {
    var manifest = Manifest.read(dir()).orElseThrow();
    assertThat(manifest.edition()).isEqualTo("java");
    assertThat(manifest.properties())
        .as("in order of id; the property that failed on its example never reached its tries")
        .extracting(Manifest.Property::id)
        .containsExactly(
            OWN_ID,
            "com.example.SortProperties#passesOnExamplesAlone()",
            SMALL,
            "com.example.SortProperties#sortKeepsSize()");
    var small = manifest.property(SMALL).orElseThrow();
    assertThat(small.method()).isEqualTo("smallNumbersOnly");
    assertThat(small.seeded()).isEqualTo("random");
    assertThat(small.profile()).isEqualTo("local");
    assertThat(small.at()).contains(new Manifest.At("com/example/SortProperties.java", 28));
    assertThat(manifest.property(OWN_ID).orElseThrow().key()).isEqualTo("id.sum.small");
  }

  @Test
  void aFoundCounterexampleHasOneIdInItsFileAndItsEvent() {
    var manifest = Manifest.read(dir()).orElseThrow();
    for (var property : new String[] {SMALL, OWN_ID}) {
      var saved = Counterexamples.read(dir(), property).orElseThrow();
      var failed = (Event.Failed) Event.read(dir(), property).orElseThrow();
      var written = saved.id().orElseThrow();
      assertThat(failed.id()).contains(written);
      assertThat(Store.hash(property, saved.choices().text())).isEqualTo(written);
      assertThat(saved.idFor("renamed#since()")).isEqualTo(written);
      assertThat(failed.seed()).contains(saved.seedText());
      assertThat(saved.seedText())
          .as("the run that found it")
          .isEqualTo(manifest.property(property).orElseThrow().seed());
      assertThat(failed.rerun().orElseThrow()).startsWith("proptastic run --only='");
    }
    var all = Counterexamples.readAll(dir());
    assertThat(all.saved()).hasSize(2);
    assertThat(all.refused()).isEmpty();
    assertThat(Counterexamples.read(dir(), "com.example.SortProperties#sortKeepsSize()")).isEmpty();
  }

  @Test
  void everyEventIsOneRunsAndSaysHowItEnded() {
    var all = Event.readAll(dir());
    assertThat(all).hasSize(5);
    var runs = new HashSet<String>();
    all.forEach(event -> runs.add(event.stamp().orElseThrow().run()));
    assertThat(runs).as("one test process").hasSize(1);
    long before = Moment.parse("2026-12-03T03:56:14.900Z").orElseThrow();
    long after = Moment.parse("2026-12-03T03:56:16Z").orElseThrow();
    assertThat(all).allMatch(event -> event.startedSince(before));
    assertThat(all).noneMatch(event -> event.startedSince(after));
    var pinned =
        (Event.Failed)
            Event.read(dir(), "com.example.SortProperties#pinnedExampleFails()").orElseThrow();
    assertThat(pinned.example()).contains(1L);
    assertThat(pinned.id()).isEmpty();
    var passed =
        (Event.Passed)
            Event.read(dir(), "com.example.SortProperties#sortKeepsSize()").orElseThrow();
    assertThat(passed.howSure().orElseThrow().unit()).isEqualTo("tries");
    assertThat(passed.targets().orElseThrow()).containsEntry("", 28.0);
  }

  @Test
  void theCorpusIsEachPropertysKeyWithItsEntriesHashedAndFingerprinted() {
    var manifest = Manifest.read(dir()).orElseThrow();
    var root = Fixtures.dir("java/corpus");
    var kept = CorpusFiles.read(root);
    assertThat(kept).hasSize(4);
    int described = 0;
    for (var property : manifest.properties()) {
      var dir = CorpusFiles.dir(root, property.key());
      var found = kept.stream().filter(each -> each.dir().equals(dir)).findFirst();
      if (found.isEmpty()) {
        continue;
      }
      var description = found.get().property().orElseThrow();
      assertThat(description.key()).isEqualTo(property.key());
      assertThat(description.shape()).isEqualTo(property.domains());
      assertThat(description.domain()).isEqualTo(CorpusFiles.fingerprint(property.domains()));
      for (var entry : found.get().entries()) {
        assertThat(entry.hash()).isEqualTo(CorpusFiles.hash(entry.choices()));
        assertThat(entry.staleUnder(description.domain())).isFalse();
      }
      described++;
    }
    assertThat(described).isEqualTo(4);
    var own = CorpusFiles.kept(CorpusFiles.dir(root, "id.sum.small"));
    assertThat(own.entries().get(0).input()).isEqualTo("xs = [0, 0, 0]");
    var saved = Counterexamples.read(dir(), OWN_ID).orElseThrow();
    assertThat(own.entries().get(0).choices())
        .as("the counterexample, kept")
        .isEqualTo(saved.choices());
  }
}
