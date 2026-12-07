package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.Settings;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The random stream a seed keys: seeds a few apart draw unrelated values. */
class StreamTest {
  private static final int SEEDS = 64;
  private static final int TRIES = 20;

  @BeforeEach
  void freshly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.CORPUS, "off");
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.CORPUS);
  }

  /** Any 64 bits, evenly: two draws alike only if their streams are. */
  private static final Domain<Long> BITS = Domain.of("bits", source -> source.even(-1L));

  /**
   * Seeds 1 to 64 draw no value in common: once, seed 2's stream was seed 1's a few draws on, as
   * the seed was multiplied by the stream's own step.
   */
  @Test
  void nearbySeedsDrawUnrelatedValues() {
    var seen = new HashSet<Long>();
    for (long seed = 1; seed <= SEEDS; seed++) {
      for (long value : drawn(seed)) {
        assertThat(seen.add(value)).as("seed %d drew %d again", seed, value).isTrue();
      }
    }
  }

  @Test
  void aSeedDrawsTheSameValuesEachRun() {
    assertThat(drawn(7)).isEqualTo(drawn(7));
  }

  private static List<Long> drawn(long seed) {
    var drawn = new ArrayList<Long>();
    forAll(BITS)
        .seed(seed)
        .tries(TRIES)
        .allow("nondeterministic", "counts its checks")
        .check(drawn::add);
    return drawn;
  }
}
