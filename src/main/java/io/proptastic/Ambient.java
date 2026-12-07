package io.proptastic;

import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The default locale and time zone a try of an {@code .ambient()} property runs under (decision
 * 162): drawn after the property's own draws, a locale, {@code Locale.ROOT} first, then tr-TR,
 * de-DE, ar and th-TH-u-nu-thai, and a zone from the calendar's, UTC first. Each is one choice, so
 * a failure shrinks toward {@code Locale.ROOT} and UTC. They're set as the JVM's defaults for the
 * check and the JVM's own put back after, even when the check throws, under a lock every such
 * property shares.
 */
final class Ambient {
  private Ambient() {}

  /**
   * The locales, the simplest first: Turkish's dotless i, the decimal comma, right to left, Thai
   * digits.
   */
  static final List<Locale> LOCALES =
      List.of(
          Locale.ROOT,
          Locale.forLanguageTag("tr-TR"),
          Locale.forLanguageTag("de-DE"),
          Locale.forLanguageTag("ar"),
          Locale.forLanguageTag("th-TH-u-nu-thai"));

  /** What a try ran under. */
  record Drawn(Locale locale, ZoneId zone) {
    /** Whether it's the simplest of both, which a pin runs under. */
    boolean plain() {
      return locale.equals(Locale.ROOT) && zone.equals(PLAIN.zone());
    }

    /** The locale as a fact shows it. */
    String localeShown() {
      return locale.equals(Locale.ROOT) ? "Locale.ROOT" : locale.toLanguageTag();
    }
  }

  /** {@code Locale.ROOT} and UTC: what a pinned example runs under. */
  static final Drawn PLAIN = new Drawn(Locale.ROOT, ZoneDomain.ZONES.get(0));

  /** Every {@code .ambient()} property's lock: the defaults are the JVM's. */
  private static final ReentrantLock LOCK = new ReentrantLock();

  /** A locale and a zone, after the property's own draws. */
  static Drawn draw(Source source) {
    var locale = LOCALES.get((int) source.choice(LOCALES.size() - 1L));
    var zone = ZoneDomain.ZONES.get((int) source.choice(ZoneDomain.ZONES.size() - 1L));
    return new Drawn(locale, zone);
  }

  /**
   * Runs {@code body} on {@code values} with {@code drawn} as the defaults, then puts back the
   * JVM's.
   */
  static void under(Drawn drawn, Runner.Body body, Object[] values) throws Throwable {
    LOCK.lock();
    var locale = Locale.getDefault();
    var display = Locale.getDefault(Locale.Category.DISPLAY);
    var format = Locale.getDefault(Locale.Category.FORMAT);
    var zone = TimeZone.getDefault();
    try {
      Locale.setDefault(drawn.locale());
      TimeZone.setDefault(TimeZone.getTimeZone(drawn.zone()));
      body.run(values);
    } finally {
      Locale.setDefault(locale);
      Locale.setDefault(Locale.Category.DISPLAY, display);
      Locale.setDefault(Locale.Category.FORMAT, format);
      TimeZone.setDefault(zone);
      LOCK.unlock();
    }
  }
}
