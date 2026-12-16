package com.example;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.core.PropertyFailure;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

/**
 * What a failure under Failsafe says: Maven's rerun line under {@code verify}, which runs none of
 * Surefire's tests, so a failing unit test can't stop the property running. It writes the line to
 * {@code target/failsafe-rerun.txt}, which {@code just maven} runs with a unit test failing.
 */
class FailsafeIT {
  @Test
  void aFailurePrintsFailsafesRerunLine() throws IOException {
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
            " +rerun: PROPTASTIC_SEED=0x[0-9a-f]+ \\./mvnw verify -Dtest=none"
                + " -Dsurefire\\.failIfNoSpecifiedTests=false"
                + " -Dit\\.test='FailsafeIT#aFailurePrintsFailsafesRerunLine'"),
        rerun);
    Files.writeString(Path.of("target/failsafe-rerun.txt"), rerun.strip() + "\n");
  }
}
