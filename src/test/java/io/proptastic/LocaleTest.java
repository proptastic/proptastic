package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import io.proptastic.core.Statistics;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What proptastic prints is the same whatever the JVM's default locale (decision 72): a count is
 * grouped with English commas, {@code 1,501}, and a share has a point, {@code 12.5%}, on a German,
 * a Swiss, an Arabic or a Hindi machine as on an English one.
 */
class LocaleTest {
  @TempDir Path dir;

  private Locale was;

  /** Machines that write numbers otherwise: a point, an apostrophe, other digits. */
  private static final List<Locale> ELSEWHERE =
      List.of(
          Locale.GERMANY,
          Locale.forLanguageTag("de-CH"),
          Locale.forLanguageTag("fr-FR"),
          Locale.forLanguageTag("ar-EG-u-nu-arab"),
          Locale.forLanguageTag("hi-IN-u-nu-deva"));

  @BeforeEach
  void quietly() {
    was = Locale.getDefault();
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.DIR, dir.toString());
    System.setProperty(Settings.CORPUS, "off");
    System.setProperty(Statistics.SETTING, "on");
  }

  @AfterEach
  void asBefore() {
    Locale.setDefault(was);
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.DIR);
    System.clearProperty(Settings.CORPUS);
    System.clearProperty(Statistics.SETTING);
  }

  /** A failure after 1,501 tries, a classify table under it, and a pass of 2,000 tries. */
  private static List<String> printed() {
    var out = new ArrayList<String>();
    var tries = new AtomicInteger();
    var failed =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(integers())
                    .tries(2_000)
                    .seed(0x5eedL)
                    .check(
                        number -> {
                          classify(number < 0, "negative");
                          assertThat(tries.incrementAndGet()).isLessThanOrEqualTo(1_500);
                        }));
    out.add(failed.report());
    var stdout = new ByteArrayOutputStream();
    var console = System.out;
    System.setOut(new PrintStream(stdout, true, StandardCharsets.UTF_8));
    try {
      forAll(integers()).tries(2_000).seed(0x5eedL).check(number -> classify(number < 0, "neg"));
    } finally {
      System.setOut(console);
    }
    out.add(stdout.toString(StandardCharsets.UTF_8));
    return out;
  }

  @Test
  void countsAndSharesReadTheSameInEveryLocale() {
    Locale.setDefault(Locale.ROOT);
    var english = printed();
    assertThat(english.get(0)).contains("after 1,501 tries");
    assertThat(english.get(1)).contains("passed 2,000 tries").containsPattern("\\d\\.\\d%");
    for (var locale : ELSEWHERE) {
      Locale.setDefault(locale);
      assertThat(printed()).as("in %s", locale).isEqualTo(english);
    }
  }
}
