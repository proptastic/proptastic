package cheatsheet;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.SUNDAY;
import static java.time.Duration.ofMinutes;
import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.serials.Serial;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

/** docs/cheatsheet.mdx: the domains past numbers, strings and collections. */
class MoreDomainsTest {
  @Test
  void timesAndDates() {
    // snippet: cheatsheet-dates
    var days = dates().atLeast(LocalDate.of(2026, 1, 1));
    var weekdays = dates().excluding(SATURDAY, SUNDAY);
    var slots = times().atLeast(LocalTime.NOON).every(ofMinutes(15));
    var moments = instants();
    var waits = durations().atLeast(Duration.ZERO);
    var zoned = dateTimes().inZones(zones());
    var cells = dates().inSerials(Serial.EXCEL_1900);
    // end snippet
    forAll(days, weekdays, slots, moments, waits, zoned)
        .tries(10)
        .check((day, weekday, slot, moment, wait, at) -> assertThat(wait.isNegative()).isFalse());
    forAll(cells).tries(10).check(cell -> assertThat(cell).isNotNaN());
  }

  @Test
  void numbersAndFormats() {
    // snippet: cheatsheet-formats
    var prices = decimals().places(2).atLeast(BigDecimal.ZERO);
    var huge = bigIntegers();
    var ids = uuids();
    var cards = luhnNumbers();
    var accounts = ibans();
    var typos = isbns().mistyped();
    var skus = strings().matching("[A-Z]{3}-[0-9]{4}");
    var payloads = bytes().ofSize(atMost(64));
    var encoded = bytes().inBase64();
    // end snippet
    forAll(prices, huge, ids, cards, accounts, typos)
        .tries(10)
        .check((price, big, id, card, account, typo) -> assertThat(price.scale()).isLessThan(3));
    forAll(skus, payloads, encoded)
        .tries(10)
        .check((sku, payload, text) -> assertThat(payload.length).isLessThanOrEqualTo(64));
  }
}
