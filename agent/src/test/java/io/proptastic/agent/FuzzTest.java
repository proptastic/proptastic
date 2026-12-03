package io.proptastic.agent;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.atLeast;
import static io.proptastic.bounds.Bounds.atMost;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.Domain;
import io.proptastic.Fuzzing;
import io.proptastic.branches.Header;
import io.proptastic.core.PropertyFailure;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The search fuzz's worker arms (decision 67), on code the agent rewrote for coverage: it finds
 * what random tries don't, a header of six codes that must each be one value, code by code.
 */
class FuzzTest {
  private static Domain<List<Integer>> codes() {
    return lists(integers().atLeast(0).atMost(31)).ofSize(atLeast(6), atMost(8));
  }

  @Test
  void aSearchClimbsToAHeaderRandomTriesMiss() {
    Fuzzing.arm(new Fuzzing.Plan(null, 1, Duration.ofSeconds(30), progress -> {}));
    long started = System.nanoTime();
    var failure = assertThrows(PropertyFailure.class, () -> forAll(codes()).check(Header::codes));
    long millis = (System.nanoTime() - started) / 1_000_000;
    assertThat(failure.getMessage()).contains("[3, 1, 4, 1, 5, 9]").contains("tries of a search");
    var result = Fuzzing.result().orElseThrow();
    assertThat(result.found()).isTrue();
    System.out.printf(
        "FUZZ found the header in %d ms, %d tries%n", millis, result.progress().tries());

    // far more random tries than the search took find nothing: one in a billion is 3 1 4 1 5 9
    forAll(codes()).seed(1).tries(1_000_000).check(Header::codes);
  }

  @Test
  void aSearchThatFindsNothingSaysWhatItReached() {
    Fuzzing.arm(new Fuzzing.Plan(null, 2, Duration.ofMillis(500), progress -> {}));
    forAll(codes()).check(Header::read);
    var result = Fuzzing.result().orElseThrow();
    assertThat(result.found()).isFalse();
    assertThat(result.progress().tries()).isPositive();
    assertThat(result.progress().edgesReached()).isPositive();
    assertThat(result.progress().edgesLoaded())
        .isGreaterThanOrEqualTo(result.progress().edgesReached());
  }
}
