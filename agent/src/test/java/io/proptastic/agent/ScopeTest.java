package io.proptastic.agent;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The agent's argument: packages, then after a semicolon what's added to them. */
class ScopeTest {
  @Test
  void packagesAloneMeanSwitchPoints() {
    var scope = Scope.of("com.example, org/acme/");
    assertThat(scope.packages()).isEqualTo(List.of("com/example/", "org/acme/"));
    assertThat(scope.modes()).isEqualTo(Set.of(Scope.Mode.POINTS));
  }

  @Test
  void modesFollowASemicolon() {
    assertThat(Scope.of("com/example/;coverage").modes()).isEqualTo(Set.of(Scope.Mode.COVERAGE));
    assertThat(Scope.of("com/example/;points,coverage").modes())
        .isEqualTo(Set.of(Scope.Mode.POINTS, Scope.Mode.COVERAGE));
  }
}
