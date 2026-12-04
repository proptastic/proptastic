package com.example;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.PropertyFailure;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

/** What a failure under Surefire says and leaves: Maven's own rerun line, under target/. */
class SurefireProperties {
  @Test
  void aFailurePrintsMavensRerunLine() {
    var failed =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(lists(integers()))
                    .check(xs -> assertEquals(xs.size(), new HashSet<>(xs).size())));
    var rerun =
        failed.report().lines().filter(line -> line.contains("rerun:")).findFirst().orElseThrow();
    assertTrue(
        rerun.matches(
            " +rerun: PROPTASTIC_SEED=0x[0-9a-f]+ \\./mvnw test"
                + " -Dtest='SurefireProperties#aFailurePrintsMavensRerunLine'"),
        rerun);
    assertTrue(failed.report().contains("shrunk counterexample: xs = [0, 0]"), failed.report());
  }

  /** The events file is named by decision 90: the id made safe, then its SHA-256's first 8. */
  @Test
  void eventsGoUnderTarget() {
    forAll(integers()).tries(5).check(number -> assertEquals(number, number));
    var events =
        Path.of(
            "target/proptastic/events",
            "com.example.SurefireProperties_eventsGoUnderTarget__-f4b9c484.json");
    assertTrue(Files.exists(events), events.toString());
  }
}
