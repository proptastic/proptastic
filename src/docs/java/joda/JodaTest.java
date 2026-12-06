package joda;

import static io.proptastic.Proptastic.*;
import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.SUNDAY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.Domain;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.joda.money.CurrencyUnit;
import org.joda.money.Money;
import org.joda.time.DateTimeConstants;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/guides/domains.mdx: Joda-Time's dates and Joda-Money's amounts, by map and domain. */
class JodaTest {
  // snippet: joda-dates
  static Domain<org.joda.time.LocalDate> jodaWeekdays() {
    return dates()
        .atLeast(java.time.LocalDate.of(2026, 1, 1))
        .atMost(java.time.LocalDate.of(2026, 12, 31))
        .excluding(SATURDAY, SUNDAY)
        .map(
            day ->
                new org.joda.time.LocalDate(
                    day.getYear(), day.getMonthValue(), day.getDayOfMonth()))
        .writtenAs(day -> "org.joda.time.LocalDate.parse(\"" + day + "\")");
  }

  // end snippet

  @Tag("failing")
  // snippet: joda-settles-on-a-weekday
  @Test
  void aTradeSettlesOnAWeekday() {
    forAll(jodaWeekdays())
        .check(
            trade ->
                assertThat(Settlement.settle(trade).getDayOfWeek())
                    .isLessThanOrEqualTo(DateTimeConstants.FRIDAY));
  }

  // end snippet

  // snippet: joda-money
  static final CurrencyUnit[] CURRENCIES = {
    CurrencyUnit.USD,
    CurrencyUnit.JPY,
    CurrencyUnit.GBP,
    CurrencyUnit.of("BHD"),
    CurrencyUnit.of("KWD")
  };

  /** An amount drawn as minor units: always valid for its currency. */
  static Domain<Money> money() {
    var minorUnits = longs().atLeast(-1_000_000_000).atMost(1_000_000_000);
    return domain(elements(CURRENCIES), minorUnits, Money::ofMinor)
        .writtenAs(amount -> "Money.parse(\"" + amount + "\")");
  }

  // end snippet

  // snippet: joda-money-properties
  @Test
  void addingThenTakingAwayGivesTheAmountBack() {
    forAll(money(), longs().atLeast(-1_000_000).atMost(1_000_000))
        .check(
            (amount, minor) -> {
              var other = Money.ofMinor(amount.getCurrencyUnit(), minor);

              assertEquals(amount, amount.plus(other).minus(other));
            });
  }

  @Test
  void aSplitSumsBackToTheWhole() {
    forAll(money(), integers().atLeast(1).atMost(12))
        .check(
            (amount, parts) -> {
              var share = amount.dividedBy(parts, RoundingMode.DOWN);
              var others = share.multipliedBy(parts - 1);
              var last = amount.minus(others);

              assertEquals(amount, others.plus(last));
              var over = last.minus(share).abs();
              assertThat(over.getAmountMinorLong()).isLessThan(parts);
            });
  }

  @Test
  void roundingAFeeKeepsTheCurrencysPlaces() {
    var rates = decimals().atLeast(BigDecimal.ZERO).atMost(BigDecimal.ONE);
    forAll(money(), rates.places(4))
        .check(
            (amount, rate) -> {
              var fee = amount.multipliedBy(rate, RoundingMode.HALF_EVEN);
              var places = amount.getCurrencyUnit().getDecimalPlaces();

              assertThat(fee.getAmount().scale()).isLessThanOrEqualTo(places);
              var exact = amount.getAmount().multiply(rate);
              var off = fee.getAmount().subtract(exact).abs();
              var halfAMinorUnit = new BigDecimal("0.5").movePointLeft(places);
              assertThat(off).isLessThanOrEqualTo(halfAMinorUnit);
            });
  }

  // end snippet

  @Tag("failing")
  // snippet: joda-money-fee
  @Test
  void aFeeIsNeverZero() {
    var onePercent = new BigDecimal("0.01");
    forAll(money().filter(amount -> !amount.isZero()))
        .check(
            amount -> {
              var fee = amount.multipliedBy(onePercent, RoundingMode.HALF_EVEN);
              assertThat(fee.isZero()).isFalse();
            });
  }

  // end snippet

  /** The page's claim about the fee above: zero up to and including 50 cents, not past it. */
  @Test
  void aFeeIsZeroUpToHalfADollar() {
    var onePercent = new BigDecimal("0.01");
    var fiftyCents = Money.of(CurrencyUnit.USD, new BigDecimal("0.50"));
    var fiftyOneCents = Money.of(CurrencyUnit.USD, new BigDecimal("0.51"));

    assertThat(fiftyCents.multipliedBy(onePercent, RoundingMode.HALF_EVEN).isZero()).isTrue();
    assertThat(fiftyOneCents.multipliedBy(onePercent, RoundingMode.HALF_EVEN).isZero()).isFalse();
  }
}
