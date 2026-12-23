package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;

/**
 * A fuzz search's progress, which its worker passes on as it runs: about once a second, however
 * many tries that is. Timed by the clock, so in the integration tier; FuzzingTest has the rest.
 */
class FuzzProgressTest {
  @Test
  void aSearchReportsItsProgressAboutOnceASecond() {
    var progress = new ArrayList<Fuzzing.Progress>();
    Fuzzing.arm(new Fuzzing.Plan(null, 3, Duration.ofMillis(2_500), progress::add));
    forAll(integers()).check(number -> {});
    // at one second and at two, and a third if the last try runs past the budget
    assertThat(progress).hasSizeBetween(1, 3);
  }
}
