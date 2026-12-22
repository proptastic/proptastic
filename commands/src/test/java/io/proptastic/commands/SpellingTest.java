package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** A command written the CLI's way, Gradle's and Maven's (decision 102). */
class SpellingTest {
  @Test
  void theClisCommandIsItsNameItsWordsAndItsOptions() {
    assertThat(Spelling.CLI.command("run", "--only='A#b()'", "--seed=0x1"))
        .isEqualTo("proptastic run --only='A#b()' --seed=0x1");
    assertThat(Spelling.CLI.command("example", "--id=c00000001", "--propose"))
        .isEqualTo("proptastic example c00000001 --propose");
  }

  @Test
  void gradlesIsATaskWithProjectProperties() {
    var gradle = new Spelling("./gradlew :core:proptastic", Spelling.Style.TASK, "");
    assertThat(gradle.command("run", "--only='A#b()'", "--no-shrink"))
        .isEqualTo("./gradlew :core:proptasticRun -Pproptastic.only='A#b()' -Pproptastic.noShrink");
    assertThat(gradle.command("example", "--id=c00000001"))
        .isEqualTo("./gradlew :core:proptasticExample -Pproptastic.id=c00000001");
  }

  @Test
  void anOptionGivenTwiceIsOnePropertyAsABuildKeepsOnlyOneOfAName() {
    var words = new String[] {"--only='a*'", "--only=b", "--only='c*'", "--only='d*'", "--replay"};
    var maven = new Spelling("./mvnw proptastic", Spelling.Style.GOAL, "");
    assertThat(maven.command("run", words))
        .isEqualTo("./mvnw proptastic:run -Dproptastic.only='a*',b,'c*,d*' -Dproptastic.replay");
    assertThat(Spelling.CLI.command("run", words))
        .isEqualTo("proptastic run --only='a*' --only=b --only='c*' --only='d*' --replay");
  }

  @Test
  void mavensIsAGoalWithUserPropertiesAndWhatFollowsEveryCommand() {
    var maven = new Spelling("./mvnw proptastic", Spelling.Style.GOAL, "-pl core");
    assertThat(maven.command("explain", "--property=sorts", "--at=A.java:3"))
        .isEqualTo(
            "./mvnw proptastic:explain -Dproptastic.property=sorts -Dproptastic.at=A.java:3 -pl"
                + " core");
  }
}
