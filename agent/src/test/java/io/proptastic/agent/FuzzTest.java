package io.proptastic.agent;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.atLeast;
import static io.proptastic.bounds.Bounds.atMost;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.Domain;
import io.proptastic.Fuzzing;
import io.proptastic.branches.Header;
import io.proptastic.branches.Limits;
import io.proptastic.core.PropertyFailure;
import java.time.Duration;
import java.util.List;
import java.util.function.IntConsumer;
import org.junit.jupiter.api.Test;

/**
 * The search fuzz's worker arms (decision 69), on code the agent rewrote for coverage: it finds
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

  /**
   * Magic values, which coverage alone climbs to only by chance, one byte in 256 at a time: the
   * values the code compared with are tried, so FUZZ and a name are found (decision 71).
   */
  @Test
  void aSearchTriesTheValuesTheCodeComparedWith() {
    Fuzzing.arm(new Fuzzing.Plan(null, 1, Duration.ofSeconds(30), progress -> {}));
    var header =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(lists(integers().atLeast(0).atMost(255)).ofSize(atLeast(4), atMost(8)))
                    .check(Header::read));
    assertThat(header.getMessage()).contains("[70, 85, 90, 90]");
    System.out.printf(
        "FUZZ found FUZZ in %d tries%n", Fuzzing.result().orElseThrow().progress().tries());

    Fuzzing.arm(new Fuzzing.Plan(null, 1, Duration.ofSeconds(30), progress -> {}));
    var name = assertThrows(PropertyFailure.class, () -> forAll(strings()).check(Header::named));
    assertThat(name.getMessage()).contains("\"proptastic\"");
    System.out.printf(
        "FUZZ found the name in %d tries%n", Fuzzing.result().orElseThrow().progress().tries());
  }

  /** How many tries a search of one int gets: a fifth of a second, not a climb. */
  private static final int INT_TRIES = 2_000;

  /**
   * An int the code compared with goes into an {@code integers()} choice as the choice that draws
   * it, which is not the number itself: 1000 is choice 1999, as 0, 1, -1, 2… go. Each of five
   * searches finds {@code amount == 1000} and {@code amount == -1000}, well within its tries.
   */
  @Test
  void aSearchTriesAComparedIntAsTheIntItIs() {
    for (int seed = 1; seed <= 5; seed++) {
      assertThat(searched(seed, Limits::above)).contains("amount = 1000");
      assertThat(searched(seed, Limits::below)).contains("amount = -1000");
    }
  }

  /** What a search of {@code limit} from {@code seed} failed with, or that it found nothing. */
  private static String searched(int seed, IntConsumer limit) {
    Fuzzing.arm(new Fuzzing.Plan(null, seed, Duration.ofSeconds(30), progress -> {}));
    var tries = new int[1];
    try {
      forAll(integers())
          .check(
              amount -> {
                if (++tries[0] == INT_TRIES) {
                  Fuzzing.stop();
                }
                limit.accept(amount);
              });
    } catch (PropertyFailure failure) {
      return failure.getMessage();
    }
    return "nothing found in " + INT_TRIES + " tries from seed " + seed;
  }
}
