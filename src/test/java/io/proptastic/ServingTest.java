package io.proptastic;

import static io.proptastic.Model.answer;
import static io.proptastic.Model.outcome;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.java;
import static io.proptastic.Proptastic.longs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.proptastic.core.Settings;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A model written in Java: {@code Model.serve} speaks the protocol, {@code java(…)} runs it. */
class ServingTest {
  @TempDir Path dir;

  @BeforeEach
  void quietly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.DIR, dir.toString());
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.DIR);
  }

  private static String served(String in) {
    var bytes = new ByteArrayOutputStream();
    new Serving(
            "Halves",
            List.of(outcome("even", "a number 2 divides"), outcome("odd", "one it doesn't")),
            values -> {
              var number = (Long) values.get(0);
              if (number < 0) {
                throw new IllegalArgumentException("no negatives");
              }
              return answer(number % 2 == 0 ? "even" : "odd", Map.of("half", number / 2));
            })
        .serve(
            new BufferedReader(new StringReader(in)),
            new PrintStream(bytes, true, StandardCharsets.UTF_8));
    return bytes.toString(StandardCharsets.UTF_8);
  }

  @Test
  void itSaysItsNameAndOutcomesThenAnswersEachTry() {
    assertThat(served("[4]\n[7]\n").lines())
        .containsExactly(
            "{\"model\":\"Halves\",\"outcomes\":[{\"name\":\"even\",\"about\":\"a number 2"
                + " divides\"},{\"name\":\"odd\",\"about\":\"one it doesn't\"}]}",
            "{\"outcome\":\"even\",\"answer\":{\"half\":2}}",
            "{\"outcome\":\"odd\",\"answer\":{\"half\":3}}");
  }

  @Test
  void anAnswerThatThrowsOrALineThatIsntValuesIsTheModelsError() {
    assertThat(served("[-1]\n{\"a\":1}\n").lines().skip(1))
        .containsExactly(
            "{\"error\":\"IllegalArgumentException: no negatives\"}",
            "{\"error\":\"IllegalArgumentException: a try's values are a JSON array, not"
                + " {\\\"a\\\":1}\"}");
  }

  @Test
  void aModelNamesItsOutcomes() {
    assertThatThrownBy(() -> new Serving("None", List.of(), values -> answer("x", null)))
        .hasMessageContaining("a model names its outcomes");
  }

  @Test
  void aTestFollowsAJavaModelByItsClass() {
    var was = System.out;
    var bytes = new ByteArrayOutputStream();
    System.setOut(new PrintStream(bytes, true, StandardCharsets.UTF_8));
    try {
      forAll(longs().atLeast(0).atMost(3000))
          .seed(0x5eed)
          .follows(
              java(LeapModel.class), year -> year % 4 == 0 && (year % 100 != 0 || year % 400 == 0));
    } finally {
      System.setOut(was);
    }
    assertThat(bytes.toString(StandardCharsets.UTF_8))
        .startsWith("followed model LeapYear on 100 tries (Java)");
  }

  @Test
  void aJavaModelsErrorFailsTheProperty() {
    assertThatThrownBy(
            () ->
                forAll(longs().atLeast(-5).atMost(-1))
                    .seed(0x5eed)
                    .follows(java(LeapModel.class), year -> false))
        .hasMessageContaining(
            "the model LeapYear said: IllegalArgumentException: no year before 0");
  }
}
