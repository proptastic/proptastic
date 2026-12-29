package bench;

import static io.proptastic.Proptastic.assume;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;
import static io.proptastic.Proptastic.lists;
import static io.proptastic.Proptastic.longs;
import static io.proptastic.Proptastic.steps;
import static io.proptastic.Proptastic.strings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What's timed: the same properties, by the same names, in every edition of proptastic. Those that
 * fail are timed to the end of shrinking and the report.
 */
final class Scenarios {
  /** The seed every scenario draws from, so two runs time the same work. */
  private static final long SEED = 0x5eed;

  static final List<Scenario> ALL =
      List.of(
          passes("integer", Scenarios::integer),
          passes("integers", Scenarios::fourIntegers),
          passes("list", Scenarios::list),
          passes("string", Scenarios::string),
          passes("strings", Scenarios::listOfStrings),
          passes("pattern", Scenarios::pattern),
          passes("map", Scenarios::mapped),
          passes("filter", Scenarios::filtered),
          passes("assume", Scenarios::assumed),
          passes("steps", Scenarios::counter),
          passes("every-state", () -> shop(5)),
          passes("suite", Scenarios::suite),
          fails("shrink-integer", Scenarios::shrinkInteger),
          fails("shrink-list", Scenarios::shrinkList),
          fails("shrink-string", Scenarios::shrinkString),
          fails("shrink-steps", Scenarios::shrinkSteps),
          new Scenario("every-state-100", false, true, () -> shop(100)));

  private Scenarios() {}

  private static Scenario passes(String name, Runnable check) {
    return new Scenario(name, false, false, check);
  }

  private static Scenario fails(String name, Runnable check) {
    return new Scenario(name, true, false, check);
  }

  private static void holds(boolean held) {
    if (!held) {
      throw new AssertionError("it doesn't hold");
    }
  }

  /** As many properties as a large project has, one try each: what each costs besides its tries. */
  private static void suite() {
    for (int number = 0; number < 300; number++) {
      forAll(integers())
          .id("suite-" + number)
          .seed(SEED)
          .tries(1)
          .check(drawn -> holds(drawn != null));
    }
  }

  private static void integer() {
    forAll(integers()).id("integer").seed(SEED).check(number -> holds(number.equals(number + 0)));
  }

  private static void fourIntegers() {
    forAll(integers(), integers(), integers(), integers())
        .id("integers")
        .seed(SEED)
        .check((one, two, three, four) ->
            holds((one ^ two ^ three ^ four) == (four ^ three ^ two ^ one)));
  }

  private static void list() {
    forAll(lists(integers()))
        .id("list")
        .seed(SEED)
        .check(list -> {
          var sorted = new ArrayList<>(list);
          Collections.sort(sorted);
          holds(sorted.size() == list.size());
        });
  }

  private static void string() {
    forAll(strings())
        .id("string")
        .seed(SEED)
        .check(text -> holds(text.codePointCount(0, text.length()) <= text.length()));
  }

  private static void listOfStrings() {
    forAll(lists(strings()))
        .id("strings")
        .seed(SEED)
        .check(texts ->
            holds(
                texts.stream().allMatch(text -> text.length() <= String.join("", texts).length())));
  }

  private static void pattern() {
    forAll(strings().matching("[a-z]{1,8}@[a-z]{1,8}\\.(com|org)"))
        .id("pattern")
        .seed(SEED)
        .check(address -> holds(address.contains("@")));
  }

  private static void mapped() {
    forAll(integers().map(number -> List.of(number, number)))
        .id("map")
        .seed(SEED)
        .check(pair -> holds(pair.size() == 2));
  }

  private static void filtered() {
    forAll(integers().filter(number -> number % 2 == 0))
        .id("filter")
        .seed(SEED)
        .check(number -> holds(number % 2 == 0));
  }

  private static void assumed() {
    forAll(integers())
        .id("assume")
        .seed(SEED)
        .check(number -> {
          assume(number % 2 == 0);
          holds(number % 2 == 0);
        });
  }

  private static void counter() {
    forAll(
            steps(() -> new long[1])
                .step("add", longs().atLeast(0).atMost(9), (total, number) -> total[0] += number)
                .step("clear", total -> total[0] = 0)
                .invariant("never below 0", total -> total[0] >= 0))
        .id("steps")
        .seed(SEED)
        .check();
  }

  /** What a shop took and gave back. */
  private static final class Purchase {
    private long paid;
    private long refunded;

    private void refund(long gold) {
      if (gold <= paid - refunded) {
        refunded += gold;
      }
    }
  }

  private static void shop(long most) {
    var gold = longs().atLeast(1).atMost(most);
    forAll(
            steps(Purchase::new)
                .step(
                    "pay",
                    gold,
                    (purchase, paid) -> {
                      assume(purchase.paid + paid <= most * 4);
                      purchase.paid += paid;
                    })
                .step("refund", gold, Purchase::refund)
                .invariant("never refund more than was paid", shop -> shop.refunded <= shop.paid))
        .id("every-state")
        .seed(SEED)
        .inEveryState(shop -> List.of(shop.paid, shop.refunded))
        .limit(100_000_000)
        .check();
  }

  private static void shrinkInteger() {
    forAll(integers()).id("shrink-integer").seed(SEED).check(number -> holds(number < 1_000));
  }

  private static void shrinkList() {
    forAll(lists(integers()))
        .id("shrink-list")
        .seed(SEED)
        .check(list -> holds(list.stream().mapToLong(number -> number).sum() < 1_000));
  }

  private static void shrinkString() {
    forAll(strings())
        .id("shrink-string")
        .seed(SEED)
        .check(text -> holds(text.codePointCount(0, text.length()) < 5));
  }

  private static void shrinkSteps() {
    forAll(
            steps(() -> new long[1])
                .step("add", longs().atLeast(0).atMost(9), (total, number) -> total[0] += number)
                .step("clear", total -> total[0] = 0)
                .invariant("under 20", total -> total[0] < 20))
        .id("shrink-steps")
        .seed(SEED)
        .check();
  }
}
