package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

/** proptastic-rs's choices tests, the same text read and refused with the same words. */
class ChoicesTest {
  @Test
  void choicesAreReadWithTheirBounds() {
    var choices = Choices.parse("1/1 124/255 0/18446744073709551615 7");
    assertThat(choices.text()).isEqualTo("1/1 124/255 0/18446744073709551615 7");
    assertThat(choices.size()).isEqualTo(4);
    assertThat(choices.values()).containsExactly(1L, 124L, 0L, 7L);
    assertThat(Choices.parse("18446744073709551615/1").values()).containsExactly(-1L);
  }

  @Test
  void noChoicesIsAnEmptySequence() {
    var choices = Choices.parse("");
    assertThat(choices.size()).isZero();
    assertThat(choices.text()).isEmpty();
  }

  @Test
  void whatIsntAChoiceIsSaid() {
    for (var text : List.of("1/x", "-1/2", "1/2/3", "a", "+1/1", "01/1", "1/", "/1", "1/1\t0/1")) {
      assertThatThrownBy(() -> Choices.parse(text)).as(text).hasMessageContaining("isn't a choice");
    }
    for (var text : List.of(" ", "1/1 ", " 1/1", "1/1  0/1")) {
      assertThatThrownBy(() -> Choices.parse(text))
          .as(text)
          .hasMessageContaining("a space too many");
    }
    assertThatThrownBy(() -> Choices.parse("18446744073709551616/1"))
        .hasMessage(
            "`18446744073709551616/1` isn't a choice, which is a value and its bound, as"
                + " `124/255`");
    assertThatThrownBy(() -> Choices.parse("1/1 "))
        .hasMessage(
            "`1/1 ` has a space too many: choices are one space apart, with none before the first"
                + " or after the last");
  }
}
