package io.proptastic.agent;

import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.CoverageAccess;
import io.proptastic.branches.Branchy;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * Coverage probes, rewritten in beside the switch points (decision 66): a different path through
 * the code counts different edges, the same path the same ones, and the agent says how many probes
 * it added.
 */
class CoverageTest {
  private static Set<Integer> edges(Supplier<?> run) {
    CoverageAccess.clear();
    var result = run.get();
    var edges = CoverageAccess.edges();
    assertThat(result).isNotNull();
    return edges;
  }

  @Test
  void eachSideOfABranchCountsItsOwnEdges() {
    var negative = edges(() -> Branchy.sign(-5));
    var zero = edges(() -> Branchy.sign(0));
    var positive = edges(() -> Branchy.sign(5));
    assertThat(negative).isNotEmpty().isNotEqualTo(zero).isNotEqualTo(positive);
    assertThat(zero).isNotEqualTo(positive);
  }

  @Test
  void theSamePathCountsTheSameEdges() {
    assertThat(edges(() -> Branchy.sign(7))).isEqualTo(edges(() -> Branchy.sign(9)));
    assertThat(edges(() -> Branchy.day(3))).isEqualTo(edges(() -> Branchy.day(4)));
  }

  @Test
  void switchCasesAndHandlersAreEdgesToo() {
    assertThat(edges(() -> Branchy.day(0))).isNotEqualTo(edges(() -> Branchy.day(6)));
    assertThat(edges(() -> Branchy.day(0))).isNotEqualTo(edges(() -> Branchy.day(3)));
    assertThat(edges(() -> Branchy.parsed("12"))).isNotEqualTo(edges(() -> Branchy.parsed("x")));
  }

  @Test
  void theAgentSaysHowManyProbesItAdded() {
    Branchy.sign(1);
    assertThat(CoverageAccess.added()).isPositive();
  }
}
