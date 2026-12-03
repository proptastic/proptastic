package io.proptastic;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The coverage map the agent's probes count into (decision 66), as rewritten code calls it. */
class ProbesTest {
  @Test
  void anEdgeIsAPairOfProbesInARowAndItsCountSaturates() {
    Probes.clear();
    for (int pass = 0; pass < 300; pass++) {
      Probes.clear();
      Probes.hit(1);
      Probes.hit(2);
    }
    var once = Probes.counts();
    Probes.clear();
    for (int pass = 0; pass < 300; pass++) {
      Probes.hit(7);
    }
    var counts = Probes.counts();
    assertThat(counts).contains(255);
    assertThat(once).contains(1);
    Probes.clear();
    assertThat(Probes.counts()).containsOnly(0);
  }

  @Test
  void withoutTheAgentNoProbesWereAdded() {
    assertThat(Probes.added()).isZero();
  }
}
