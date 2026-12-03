package io.proptastic.agent.classfile;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** A probe's id depends only on its method and place, so a corpus means the same tomorrow. */
class ProbedTest {
  @Test
  void anIdIsTheSameEveryTimeAndDiffersByPlace() {
    var method = "com/example/Header.parse([B)I";
    assertThat(Probed.id(method, 3)).isEqualTo(Probed.id(method, 3));
    assertThat(Probed.id(method, 3)).isNotEqualTo(Probed.id(method, 4));
    // FNV-1a of "com/example/Header.parse([B)I#0", worked out apart from this code
    assertThat(Probed.id(method, 0)).isEqualTo(0x3c3d500c);
  }
}
