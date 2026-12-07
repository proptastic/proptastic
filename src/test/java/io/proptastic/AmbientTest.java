package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@code .ambient()}: each try under a drawn default locale and zone (decision 162). */
class AmbientTest {
  @BeforeEach
  void freshly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.CORPUS, "off");
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.CORPUS);
  }

  @Test
  void eachTryRunsUnderADrawnLocaleAndZoneAndTheJvmsComeBack() {
    var locale = Locale.getDefault();
    var zone = TimeZone.getDefault();
    var locales = new HashSet<Locale>();
    var zones = new HashSet<ZoneId>();
    forAll(integers())
        .ambient()
        .seed(0x5eedL)
        .tries(500)
        .check(
            number -> {
              locales.add(Locale.getDefault());
              zones.add(TimeZone.getDefault().toZoneId());
            });
    assertThat(locales).containsExactlyInAnyOrderElementsOf(Ambient.LOCALES);
    assertThat(zones).containsExactlyInAnyOrderElementsOf(ZoneDomain.ZONES);
    assertThat(Locale.getDefault()).isEqualTo(locale);
    assertThat(TimeZone.getDefault()).isEqualTo(zone);
  }

  @Test
  void aFailureOnlyALocaleCausesKeepsItAndNamesIt() {
    var locale = Locale.getDefault();
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(integers())
                    .ambient()
                    .seed(0x5eedL)
                    .check(
                        number -> {
                          var text = String.format("%.1f", 1.5);
                          if (!text.equals("1.5")) {
                            throw new AssertionError(text);
                          }
                        }));
    var message = failure.getMessage();
    assertThat(message).contains("locale: tr-TR").contains("zone: UTC").doesNotContain("pin it");
    assertThat(message)
        .contains("! a pin runs under Locale.ROOT and UTC, and this fails under tr-TR and UTC");
    assertThat(message).contains("number = 0");
    assertThat(Locale.getDefault()).isEqualTo(locale);
  }

  @Test
  void aFailureThatNeedsNoneKeepsItsPin() {
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(integers())
                    .ambient()
                    .seed(0x5eedL)
                    .check(
                        number -> {
                          if (number > 10) {
                            throw new AssertionError("big");
                          }
                        }));
    assertThat(failure.getMessage()).contains("pin it").doesNotContain("locale:");
  }

  @Test
  void aPinnedExampleRunsUnderRootAndUtc() {
    var seen = new HashSet<String>();
    forAll(integers())
        .ambient()
        .example(7)
        .tries(0)
        .check(
            number ->
                seen.add(
                    Locale.getDefault().toLanguageTag() + " " + TimeZone.getDefault().getID()));
    assertThat(seen).containsExactly("und UTC");
  }

  @Test
  void withoutItTheDefaultsAreTheJvms() {
    var locale = Locale.getDefault();
    forAll(integers())
        .seed(1)
        .tries(50)
        .check(number -> assertThat(Locale.getDefault()).isEqualTo(locale));
  }

  @Test
  void aFailureOnlyAZoneCausesKeepsItAndThePlainLocale() {
    var zone = TimeZone.getDefault();
    var failure =
        assertThrows(
            PropertyFailure.class,
            () ->
                forAll(integers())
                    .ambient()
                    .seed(0x5eedL)
                    .check(
                        number -> {
                          if (!ZoneId.systemDefault().equals(ZoneId.of("UTC"))) {
                            throw new AssertionError(ZoneId.systemDefault());
                          }
                        }));
    assertThat(failure.getMessage())
        .contains("locale: Locale.ROOT")
        .contains("zone: " + ZoneDomain.ZONES.get(1).getId())
        .doesNotContain("pin it");
    assertThat(TimeZone.getDefault()).isEqualTo(zone);
  }

  @Test
  void theJvmsLocaleForEachCategoryComesBack() {
    var display = Locale.getDefault(Locale.Category.DISPLAY);
    var format = Locale.getDefault(Locale.Category.FORMAT);
    Locale.setDefault(Locale.Category.DISPLAY, Locale.JAPAN);
    Locale.setDefault(Locale.Category.FORMAT, Locale.CANADA_FRENCH);
    try {
      forAll(integers()).ambient().seed(1).tries(20).check(number -> {});
      assertThat(Locale.getDefault(Locale.Category.DISPLAY)).isEqualTo(Locale.JAPAN);
      assertThat(Locale.getDefault(Locale.Category.FORMAT)).isEqualTo(Locale.CANADA_FRENCH);
    } finally {
      Locale.setDefault(Locale.Category.DISPLAY, display);
      Locale.setDefault(Locale.Category.FORMAT, format);
    }
  }

  @Test
  void anotherThreadRunsUnderItOnceATryIsDone() throws InterruptedException {
    forAll(integers()).ambient().seed(1).tries(5).check(number -> {});
    var ran = new AtomicBoolean();
    var other =
        new Thread(
            () -> {
              forAll(integers()).ambient().seed(1).tries(5).check(number -> {});
              ran.set(true);
            });
    other.setDaemon(true);
    other.start();
    other.join(30_000);
    assertThat(ran).isTrue();
  }

  @Test
  void aChainHandsOnWhetherItsAmbient() {
    var locales = new HashSet<Locale>();
    forAll(integers())
        .ambient()
        .settingsTo(forAll(integers()))
        .seed(1)
        .tries(100)
        .check(number -> locales.add(Locale.getDefault()));
    assertThat(locales).hasSizeGreaterThan(1);
    var locale = Locale.getDefault();
    forAll(integers())
        .settingsTo(forAll(integers()))
        .seed(1)
        .tries(100)
        .check(number -> assertThat(Locale.getDefault()).isEqualTo(locale));
  }
}
