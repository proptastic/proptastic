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
    assertThat(scope.names()).isEqualTo(List.of("com/example/", "org/acme/"));
    assertThat(scope.modes()).isEqualTo(Set.of(Scope.Mode.POINTS));
  }

  @Test
  void aClassNamedIsThatClassAndItsNestedOnes() {
    var scope = Scope.of("com/example/Foo");
    assertThat(scope.holds("com/example/Foo")).isTrue();
    assertThat(scope.holds("com/example/Foo$Inner")).isTrue();
    assertThat(scope.holds("com/example/FooBar")).isFalse();
    assertThat(scope.holds("com/example/Bar")).isFalse();
    assertThat(Scope.of("com.example.Foo").holds("com/example/Foo")).isTrue();
  }

  @Test
  void aPackageEndsInASlashOrAStarOrIsLowerCase() {
    for (var named : List.of("com/example/", "com.example.*", "com/example/*", "com.example")) {
      var scope = Scope.of(named);
      assertThat(scope.holds("com/example/Foo")).as(named).isTrue();
      assertThat(scope.holds("com/example/inner/Bar")).as(named).isTrue();
      assertThat(scope.holds("com/examples/Foo")).as(named).isFalse();
    }
  }

  @Test
  void aNameNoClassLoadedMatchesIsSaidOnce() {
    var seen = new Seen(Scope.of("com/example/Foo,com/example/Bar,org/acme/"));
    seen.loaded("com/example/Foo");
    seen.loaded("com/example/Foo$Inner");
    seen.loaded("org/acme/deep/Thing");
    seen.loaded("com/other/Baz");
    assertThat(seen.unmatched()).isEqualTo(List.of("com/example/Bar"));
  }

  @Test
  void modesFollowASemicolon() {
    assertThat(Scope.of("com/example/;coverage").modes()).isEqualTo(Set.of(Scope.Mode.COVERAGE));
    assertThat(Scope.of("com/example/;points,coverage").modes())
        .isEqualTo(Set.of(Scope.Mode.POINTS, Scope.Mode.COVERAGE));
  }
}
