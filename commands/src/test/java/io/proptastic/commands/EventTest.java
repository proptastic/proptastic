package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** proptastic-rs's event tests, and every one of its event fixtures read whole. */
class EventTest {
  private static final String PASSED =
      "{\"schema\":\"proptastic.events/v1\",\"edition\":\"java\",\"reason\":\"property-passed\","
          + "\"property\":\"A#b\",\"run\":\"6bc3ab779dec2ae6\","
          + "\"started\":\"2026-12-03T03:56:14.945Z\",\"tries\":100,\"discarded\":0,"
          + "\"seed\":\"0x1\",\"corpus\":0,\"profile\":\"local\",\"statistics\":{},"
          + "\"durationMs\":26}";

  @Test
  void anEventIsReadByItsReason() {
    var passed = (Event.Passed) Event.parse(PASSED);
    assertThat(passed.tries()).isEqualTo(100);
    assertThat(passed.stamp().orElseThrow().run()).isEqualTo("6bc3ab779dec2ae6");
    assertThat(passed.howSure()).isEmpty();
    assertThat(passed.line()).isEqualTo(PASSED);
    var later = Event.parse(PASSED.replace("property-passed", "property-skipped"));
    assertThat(later).isEqualTo(new Event.Other("property-skipped", later.line()));
    assertThat(later.stamp()).isEmpty();
  }

  @Test
  void anEventIsThisRunsWhenItStartedAtOrAfterTheBuildStarted() {
    var event = Event.parse(PASSED);
    assertThat(event.startedSince(at("2026-12-03T03:56:14.945Z"))).isTrue();
    assertThat(event.startedSince(at("2026-12-03T03:56:14Z"))).isTrue();
    assertThat(event.startedSince(at("2026-12-03T03:56:14.946Z"))).isFalse();
    var unstamped = Event.parse(PASSED.replace("2026-12-03T03:56:14.945Z", "today"));
    assertThat(unstamped.startedSince(at("1970-01-01T00:00:00Z"))).isFalse();
    var unknown = Event.parse(PASSED.replace("property-passed", "property-skipped"));
    assertThat(unknown.startedSince(0)).isFalse();
  }

  @Test
  void whatIsntAV1EventIsSaid() {
    assertThatThrownBy(() -> Event.parse("{"))
        .hasMessageStartingWith("isn't an event proptastic can read: ");
    assertThatThrownBy(() -> Event.parse("{\"reason\":\"property-passed\"}"))
        .hasMessage("isn't an event proptastic can read: it has no schema, proptastic.events/v1");
    assertThatThrownBy(() -> Event.parse(PASSED.replace("events/v1", "events/v2")))
        .hasMessage(
            "is a proptastic.events/v2 event, and this proptastic reads proptastic.events/v1");
    assertThatThrownBy(() -> Event.parse("{\"schema\":\"proptastic.events/v1\"}"))
        .hasMessage("isn't an event proptastic can read: it has no reason");
    assertThatThrownBy(() -> Event.parse(PASSED.replace("\"tries\":100,", "")))
        .hasMessageStartingWith("isn't a property-passed event proptastic can read: ");
    var failed = Fixtures.dir("events").resolve("found-with-a-location.json");
    assertThatThrownBy(() -> Event.parse(text(failed).replace("\"shrunk\":true,", "")))
        .hasMessageStartingWith("isn't a property-failed event proptastic can read: ");
    assertThatThrownBy(() -> Event.parse(text(failed).replace("\"text\":\"xs = [0, 0]\",", "")))
        .hasMessageStartingWith("isn't a property-failed event proptastic can read: ");
  }

  @Test
  void eventsAreReadFromTheirFiles(@TempDir Path dir) throws Exception {
    assertThat(Event.readAll(dir)).isEmpty();
    assertThat(Event.read(dir, "a.B#c()")).isEmpty();
    var file = Event.file(dir, "a.B#c()");
    assertThat(file).isEqualTo(dir.resolve("events/a.B_c__-934498b3.json"));
    Files.createDirectories(file.getParent());
    Files.writeString(file, PASSED + "\n");
    Files.writeString(dir.resolve("events/notes.txt"), "not an event");
    assertThat(Event.read(dir, "a.B#c()")).isPresent();
    assertThat(Event.readAll(dir)).hasSize(1);
    Files.writeString(dir.resolve("events/broken.json"), "{");
    assertThatThrownBy(() -> Event.readAll(dir))
        .hasMessageStartingWith("couldn't read " + dir.resolve("events/broken.json") + ": ");
    Files.writeString(file, "{");
    assertThatThrownBy(() -> Event.read(dir, "a.B#c()"))
        .hasMessageStartingWith("couldn't read " + file + ": ");
    var notADirectory = dir.resolve("file");
    Files.writeString(notADirectory, "a file where the directory should be");
    assertThatThrownBy(() -> Event.readAll(notADirectory)).isInstanceOf(Failure.class);
  }

  @Test
  void everyFixtureIsReadWhole() throws Exception {
    var fixtures = new java.util.ArrayList<Path>();
    try (var listed = Files.list(Fixtures.dir("events"))) {
      listed.forEach(fixtures::add);
    }
    try (var listed = Files.list(Fixtures.dir("java/proptastic/events"))) {
      listed.forEach(fixtures::add);
    }
    assertThat(fixtures).hasSizeGreaterThanOrEqualTo(10);
    for (var fixture : fixtures) {
      var event = Event.parse(text(fixture));
      if (fixture.getFileName().toString().startsWith("run-failed")) {
        // the CLI's own event, which a plugin writes and never reads
        assertThat(event).as(fixture.toString()).isInstanceOf(Event.Other.class);
      } else {
        assertThat(event).as(fixture.toString()).isNotInstanceOf(Event.Other.class);
      }
    }
  }

  @Test
  void aPassThatFollowedAModelSaysItsModelAndOutcomes() {
    var passed = (Event.Passed) Event.parse(text(Fixtures.dir("events/follows-a-model.json")));
    assertThat(passed.howSure()).contains(new Event.HowSure(196, "runs", 0.015169));
    assertThat(passed.model().orElseThrow().proved()).containsExactly("reserve_never_overdraws");
    assertThat(passed.model().orElseThrow().version()).contains("sha256:1a2b3c4d");
    var outcomes = passed.outcomes().orElseThrow();
    assertThat(outcomes)
        .extracting(Event.Outcome::name)
        .containsExactly("reserved", "refused", "frozen");
    assertThat(outcomes.get(1).about()).isEmpty();
    assertThat(outcomes.get(2).unreachable()).contains("no draw freezes an account");
    assertThat(passed.targets()).contains(Map.of("", 3.5, "depth", 7.0));
    assertThat(passed.statistics()).isEqualTo(Map.of("overdrawn", 12L));
    assertThat(passed.budget()).contains("2s");
    assertThat(passed.corpus()).isEqualTo(4);
    assertThat(passed.discarded()).isEqualTo(3);
    assertThat(passed.profile()).isEqualTo("pr");
    assertThat(passed.durationMs()).isEqualTo(2000);
    assertThat(passed.seed()).isEqualTo("0x2a");
  }

  @Test
  void aFailureWithNoCounterexampleSaysWhyAndWhat() {
    var line = text(Fixtures.dir("events/failed-a-health-check.json"));
    var ended = (Event.Inconclusive) Event.parse(line);
    assertThat(ended.why()).isEqualTo("healthCheck");
    assertThat(ended.names()).containsExactly("filter");
    assertThat(ended.tries()).isEqualTo(9);
    assertThat(ended.discarded()).isEqualTo(91);
    assertThat(ended.seed()).isEqualTo("0x5eed");
    assertThat(ended.rerun()).isPresent();
    assertThat(ended.durationMs()).isEqualTo(31);
    assertThat(ended.rendered()).startsWith("evens failed a health check (seed 0x5eed)\n");
    assertThat(ended.stamp().orElseThrow().property()).isEqualTo("SortTest#evens");
    for (var field : java.util.List.of("why", "tries", "discarded", "seed", "rendered")) {
      assertThatThrownBy(() -> Event.parse(line.replace("\"" + field + "\":", "\"x\":")))
          .as(field)
          .hasMessageStartingWith("isn't a property-inconclusive event proptastic can read: ");
    }
  }

  @Test
  void aFailureSaysWhatFailedAndWhere() {
    var failed =
        (Event.Failed) Event.parse(text(Fixtures.dir("events/found-with-a-location.json")));
    assertThat(failed.id()).contains("c4f1a2b9e");
    assertThat(failed.input()).isEqualTo("xs = [0, 0]");
    assertThat(failed.pin()).contains(".example(List.of(0, 0))");
    assertThat(failed.failsForAny()).containsExactly("xs");
    assertThat(failed.location()).contains(new Manifest.At("com/example/SortTest.java", 21));
    assertThat(failed.assertion()).contains("sizes differ");
    assertThat(failed.rerun()).isPresent();
    assertThat(failed.shrinkSteps()).contains(12L);
    assertThat(failed.tries()).contains(7L);
    assertThat(failed.discarded()).contains(0L);
    assertThat(failed.example()).isEmpty();
    assertThat(failed.seed()).contains("0x1");
    assertThat(failed.shrunk()).isTrue();
    assertThat(failed.flaky()).isFalse();
    assertThat(failed.statistics()).contains(Map.of());
    assertThat(failed.durationMs()).contains(31L);
    assertThat(failed.rendered()).startsWith("sortKeepsSize failed");
  }

  @Test
  void statisticsAreInOrderOfTheirLabelsCodePoints() {
    var labels = "{\"b\":1,\"a\":2,\"😀\":3,\"�\":4}";
    var passed =
        (Event.Passed) Event.parse(PASSED.replace("\"statistics\":{}", "\"statistics\":" + labels));
    assertThat(List.copyOf(passed.statistics().keySet())).containsExactly("a", "b", "�", "😀");
  }

  private static long at(String text) {
    return Moment.parse(text).orElseThrow();
  }

  static String text(Path file) {
    try {
      return Files.readString(file);
    } catch (java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }
}
