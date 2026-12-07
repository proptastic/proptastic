package io.proptastic;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.java;
import static io.proptastic.Proptastic.longs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.proptastic.core.Settings;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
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
