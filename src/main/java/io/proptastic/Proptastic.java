package io.proptastic;

import io.proptastic.core.FirstSteps;
import io.proptastic.core.Handle;
import io.proptastic.core.Plain;
import io.proptastic.core.Settings;
import io.proptastic.core.Spans;
import io.proptastic.core.Step;
import io.proptastic.core.ThreadSteps;
import io.proptastic.paths.PathProfile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/// Everything a property says, behind one static import: `import static
/// io.proptastic.Proptastic.*;`. Size bounds have their own: `import static
/// io.proptastic.bounds.Bounds.*;`.
///
/// ```java
/// @Test
/// void sortKeepsSize() {
///   forAll(lists(integers()))
///       .example(List.of(0, 0))
///       .check(xs -> assertEquals(xs.size(), sort(xs).size()));
/// }
///
/// static List<Integer> sort(List<Integer> xs) {
///   return xs.stream().sorted().toList();
/// }
/// ```
public final class Proptastic {
  private Proptastic() {}

  // ---- start a property: one draw per domain, up to six; past that, draw a record

  /// A property of one value drawn from `a`: `forAll(lists(integers())).check(xs -> …)`. Its
  /// examples, settings and `check` follow it.
  ///
  /// ```java
  /// forAll(lists(integers())).check(xs -> assertEquals(xs.size(), xs.stream().sorted().count()));
  /// ```
  public static <A> Property1<A> forAll(Domain<A> a) {
    return new Property1<>(a);
  }

  /// A property of two values, one drawn from each domain in turn, which `check` takes in the same
  /// order: `forAll(balances(), amounts()).check((balance, amount) -> …)`.
  ///
  /// ```java
  /// forAll(integers(), integers())
  ///     .check((left, right) -> assertEquals(left + right, right + left));
  /// ```
  public static <A, B> Property2<A, B> forAll(Domain<A> a, Domain<B> b) {
    return new Property2<>(a, b);
  }

  /// A property of three values, one drawn from each domain in turn, which `check` takes in the
  /// same order: `forAll(balances(), amounts()).check((balance, amount) -> …)`.
  ///
  /// ```java
  /// forAll(integers(), integers(), integers())
  ///     .check((first, second, third) -> assertEquals(
  ///         Math.min(first, Math.min(second, third)), Math.min(Math.min(first, second), third)));
  /// ```
  public static <A, B, C> Property3<A, B, C> forAll(Domain<A> a, Domain<B> b, Domain<C> c) {
    return new Property3<>(a, b, c);
  }

  /// A property of four values, one drawn from each domain in turn, which `check` takes in the same
  /// order: `forAll(balances(), amounts()).check((balance, amount) -> …)`.
  ///
  /// ```java
  /// forAll(booleans(), booleans(), booleans(), booleans())
  ///     .check((north, east, south, west) ->
  ///         assertEquals(north && east && south && west, !(!north || !east || !south || !west)));
  /// ```
  public static <A, B, C, D> Property4<A, B, C, D> forAll(
      Domain<A> a, Domain<B> b, Domain<C> c, Domain<D> d) {
    return new Property4<>(a, b, c, d);
  }

  /// A property of five values, one drawn from each domain in turn, which `check` takes in the same
  /// order: `forAll(balances(), amounts()).check((balance, amount) -> …)`.
  ///
  /// ```java
  /// forAll(strings(), strings(), strings(), strings(), strings())
  ///     .check((mon, tue, wed, thu, fri) -> assertEquals(
  ///         mon.length() + tue.length() + wed.length() + thu.length() + fri.length(),
  ///         (mon + tue + wed + thu + fri).length()));
  /// ```
  public static <A, B, C, D, E> Property5<A, B, C, D, E> forAll(
      Domain<A> a, Domain<B> b, Domain<C> c, Domain<D> d, Domain<E> e) {
    return new Property5<>(a, b, c, d, e);
  }

  /// A property of six values, one drawn from each domain in turn, which `check` takes in the same
  /// order: `forAll(balances(), amounts()).check((balance, amount) -> …)`.
  ///
  /// ```java
  /// forAll(integers(), integers(), integers(), integers(), integers(), integers())
  ///     .check((one, two, three, four, five, six) ->
  ///         assertEquals(6, List.of(one, two, three, four, five, six).size()));
  /// ```
  public static <A, B, C, D, E, F> Property6<A, B, C, D, E, F> forAll(
      Domain<A> a, Domain<B> b, Domain<C> c, Domain<D> d, Domain<E> e, Domain<F> f) {
    return new Property6<>(a, b, c, d, e, f);
  }

  /// A stateful test: runs of `steps`, every invariant checked after each step.
  ///
  /// ```java
  /// forAll(steps(ArrayList<Integer>::new)
  ///         .step("add", integers(), List::add)
  ///         .step("clear", List::clear)
  ///         .invariant("its size is its count", list -> list.size() == list.stream().count()))
  ///     .check();
  /// ```
  public static <S> StatefulProperty<S> forAll(Steps<S> steps) {
    return new StatefulProperty<>(steps.script());
  }

  // ---- models a property follows

  /// A Lean model where models go, `models/lean`: `lean("Trading")` runs the program Lake built
  /// there for it, `trading`, its name in lower case with a hyphen between words (`TradingDesk` is
  /// `trading-desk`). `PROPTASTIC_MODELS` moves the directory. Build it with `lake build` before
  /// the tests run.
  ///
  /// ```java
  /// enum Op {
  ///   INCREMENT,
  ///   RESET
  /// }
  ///
  /// forAll(lists(any(Op.class))).follows(lean("Counter"), ops -> {
  ///   long count = 0;
  ///   var counts = new ArrayList<Long>();
  ///   for (var op : ops) {
  ///     count = op == Op.INCREMENT ? count + 1 : 0;
  ///     counts.add(count);
  ///   }
  ///   return counts;
  /// });
  /// ```
  public static Model lean(String name) {
    return Model.lean(Settings.models().resolve("lean"), Model.executableFor(name), name);
  }

  /// A Lean model, the executable Lake built in `project`: `lean(Path.of("lean"),
  /// "trading-oracle")`. Build it with `lake build` before the tests run.
  public static Model lean(java.nio.file.Path project, String executable) {
    return Model.lean(project, executable, executable);
  }

  /// A model in any language: an executable that speaks the model protocol, with its arguments.
  ///
  /// ```java
  /// static class LeapYearCommand {
  ///   public static void main(String[] arguments) {
  ///     var outcomes =
  ///         List.of(
  ///             Model.outcome("leap", "divisible by 4, and not by 100 unless by 400"),
  ///             Model.outcome("common", "every other year"));
  ///     Model.serve("LeapYear", outcomes, values -> {
  ///       long year = (Long) values.get(0);
  ///       boolean leap = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0);
  ///       return Model.answer(leap ? "leap" : "common", leap);
  ///     });
  ///   }
  /// }
  ///
  /// var java = System.getProperty("java.home") + "/bin/java";
  /// var classPath = System.getProperty("java.class.path");
  /// forAll(integers().atLeast(1).atMost(3000))
  ///     .follows(
  ///         command(java, "-cp", classPath, LeapYearCommand.class.getName()),
  ///         year -> Year.isLeap(year));
  /// ```
  public static Model command(String... command) {
    return Model.command(command);
  }

  /// A model written in Java: `main`'s class run as its own process with the tests' Java and class
  /// path, its `main` calling [Model#serve]: `java(LeapYearModel.class)`.
  ///
  /// ```java
  /// static class LeapYear {
  ///   public static void main(String[] arguments) {
  ///     var outcomes =
  ///         List.of(
  ///             Model.outcome("leap", "divisible by 4, and not by 100 unless by 400"),
  ///             Model.outcome("common", "every other year"));
  ///     Model.serve("LeapYear", outcomes, values -> {
  ///       long year = (Long) values.get(0);
  ///       boolean leap = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0);
  ///       return Model.answer(leap ? "leap" : "common", leap);
  ///     });
  ///   }
  /// }
  ///
  /// forAll(integers().atLeast(1).atMost(3000))
  ///     .follows(java(LeapYear.class), year -> Year.isLeap(year));
  /// ```
  public static Model java(Class<?> main, String... arguments) {
    return Model.java(main, arguments);
  }

  /// A TLA+ spec a stateful test follows, where models go: `spec("Reserve", …)` reads the state
  /// graph TLC dumped with `-dump dot,actionlabels` from `models/tla/Reserve.dot`, beside
  /// `Reserve.tla` and the `Reserve.cfg` TLC checked it by. Then the state's variables as the spec
  /// names them, and whether a state is within the constants TLC checked. The spec must keep a
  /// history variable, `last`. `PROPTASTIC_MODELS` moves the directory. With no graph there, as for
  /// a spec too big for one, the spec is followed by TLC traces: each step the runs took is judged
  /// by TLC, at `Reserve.cfg`'s constants, so the state must give every variable the spec declares.
  ///
  /// ```java
  /// class Counter {
  ///   long count;
  ///
  ///   void increment() {
  ///     count++;
  ///   }
  /// }
  ///
  /// forAll(steps(Counter::new)
  ///         .step("increment", Counter::increment)
  ///         .when(counter -> counter.count < 8))
  ///     .unreachable("Reset", "these steps never reset the counter")
  ///     .follows(spec(
  ///         "Counter", counter -> Map.of("i", counter.count), counter -> counter.count <= 8));
  /// ```
  public static <S> Spec<S> spec(
      String name,
      Function<S, java.util.Map<String, ?>> variables,
      java.util.function.Predicate<S> withinConstants) {
    var graph = Settings.models().resolve("tla").resolve(name + ".dot");
    return Spec.read(name, graph, variables, withinConstants);
  }

  /// [#spec(String, Function, java.util.function.Predicate)], its graph read from `graph` rather
  /// than where models go.
  public static <S> Spec<S> spec(
      String name,
      java.nio.file.Path graph,
      Function<S, java.util.Map<String, ?>> variables,
      java.util.function.Predicate<S> withinConstants) {
    return Spec.read(name, graph, variables, withinConstants);
  }

  // ---- stateful tests

  /// Steps to take on a state, each try on a new one from `start`: `steps(Accounts::new)`, then
  /// `.step`, `.when` and `.invariant`.
  ///
  /// ```java
  /// forAll(steps(ArrayDeque<Integer>::new)
  ///         .step("push", integers(), Deque::push)
  ///         .step("pop", Deque::pop)
  ///         .when(stack -> !stack.isEmpty()))
  ///     .check();
  /// ```
  public static <S> Steps<S> steps(Supplier<? extends S> start) {
    return new Steps<>(start, false);
  }

  /// Steps as records: each step one value drawn from `steps`, such as `any(Operation.class)` for a
  /// sealed interface of records, taken by `apply`. A failure prints each record as source, and its
  /// pin replays them: `.example(new Deposit("alice", 1L), …)`. A precondition is the record's own:
  /// skip the step with `assume(…)` in `apply`.
  public static <S, T> Steps<S> steps(
      Supplier<? extends S> start, Domain<T> steps, Steps.Step1<S, T> apply) {
    return new Steps<S>(start, true).step("step", steps, apply);
  }

  /// One step for `.example(…)` on a stateful test, by its name and its arguments: `step("deposit",
  /// "alice", 1L)`, as a failure's `pin it:` line writes it.
  ///
  /// ```java
  /// forAll(steps(ArrayList<String>::new).step("add", strings(), List::add))
  ///     .example(step("add", ""), step("add", "a"))
  ///     .check();
  /// ```
  public static Step step(String name, Object... arguments) {
    return new Step(name, java.util.Arrays.asList(arguments));
  }

  /// Values steps make that later steps use, named for what they are: `var accounts =
  /// handles("account")`. A step keeps one, `accounts.keep(bank.open())`; as a later step's
  /// argument, `.step("deposit", accounts, amounts(), …)`, they draw one the run kept. A failure
  /// prints each by its name and the order it was kept, `account1`.
  ///
  /// ```java
  /// class Bank {
  ///   final Map<Long, Long> balances = new HashMap<>();
  ///
  ///   long open() {
  ///     long account = balances.size() + 1L;
  ///     balances.put(account, 0L);
  ///     return account;
  ///   }
  /// }
  ///
  /// Handles<Long> accounts = handles("account");
  /// forAll(steps(Bank::new)
  ///         .step("open", bank -> accounts.keep(bank.open()))
  ///         .step(
  ///             "deposit",
  ///             accounts,
  ///             longs().atLeast(1).atMost(100),
  ///             (bank, account, amount) -> bank.balances.merge(account, amount, Long::sum))
  ///         .invariant("no balance below zero", bank ->
  ///             bank.balances.values().stream().allMatch(balance -> balance >= 0)))
  ///     .check();
  /// ```
  public static <T> Handles<T> handles(String name) {
    return new Handles<>(name);
  }

  /// A step's argument drawn from a domain the state gives, as it is when the run reaches the step:
  /// `.step("withdraw", fromState(account -> longs().atLeast(1).atMost(account.balance())), …)`,
  /// where `assume(amount <= account.balance())` would throw most tries away. The step's
  /// precondition is checked first, so the domain can rely on it.
  ///
  /// ```java
  /// class Account {
  ///   long balance = 100;
  /// }
  ///
  /// forAll(steps(Account::new)
  ///         .step(
  ///             "withdraw",
  ///             fromState(account -> longs().atLeast(0).atMost(account.balance)),
  ///             (account, amount) -> account.balance -= amount)
  ///         .invariant("never overdrawn", account -> account.balance >= 0))
  ///     .check();
  /// ```
  public static <S, T> Argument<S, T> fromState(Function<S, Domain<T>> domain) {
    return new FromState<>(domain);
  }

  /// The `number`th value the handles named `name` kept in a run, from 1, as a step's argument in
  /// `.example(…)`: `step("deposit", handle("account", 1), 5L)`, as a failure's `pin it:` line
  /// writes it. A step whose handle the replay hasn't kept is skipped.
  ///
  /// ```java
  /// class Bank {
  ///   long opened;
  ///
  ///   long open() {
  ///     return ++opened;
  ///   }
  /// }
  ///
  /// Handles<Long> accounts = handles("account");
  /// forAll(steps(Bank::new)
  ///         .step("open", bank -> accounts.keep(bank.open()))
  ///         .step("close", accounts, (bank, account) -> accounts.drop(account)))
  ///     .example(step("open"), step("close", handle("account", 1)))
  ///     .check();
  /// ```
  public static Handle handle(String name, int number) {
    return new Handle(name, number);
  }

  /// The steps taken on one thread before the threads start, first in `.example(…)` on steps run on
  /// threads, as a failure's `pin it:` line writes them: `.example(first(step("deposit", 100L)),
  /// thread(step("withdraw", 60L)), thread(…))`.
  ///
  /// ```java
  /// class Tickets {
  ///   private long sold;
  ///
  ///   synchronized long sell() {
  ///     return ++sold;
  ///   }
  /// }
  ///
  /// forAll(steps(Tickets::new).step("sell", tickets -> record(tickets.sell())))
  ///     .threads(2)
  ///     .example(first(step("sell")), thread(step("sell")), thread(step("sell")))
  ///     .check();
  /// ```
  public static FirstSteps first(Object... steps) {
    return new FirstSteps(java.util.Arrays.asList(steps));
  }

  /// One thread's steps for `.example(…)` on steps run on threads, as a failure's `pin it:` line
  /// writes them: `thread(step("withdraw", 60L), step("deposit", 10L))`.
  ///
  /// ```java
  /// class Tickets {
  ///   private long sold;
  ///
  ///   synchronized long sell() {
  ///     return ++sold;
  ///   }
  /// }
  ///
  /// forAll(steps(Tickets::new).step("sell", tickets -> record(tickets.sell())))
  ///     .threads(2)
  ///     .example(thread(step("sell"), step("sell")), thread(step("sell")))
  ///     .check();
  /// ```
  public static ThreadSteps thread(Object... steps) {
    return new ThreadSteps(java.util.Arrays.asList(steps));
  }

  /// A lock proptastic schedules, named for what it guards, for the state of steps run on threads:
  /// `new Account(100, lock("account"))`. Where proptastic runs steps on threads, taking it is a
  /// point where another thread may run, and a thread that asks for it while another holds it
  /// waits; a deadlock is found and named. Anywhere else it's a plain
  /// [java.util.concurrent.locks.ReentrantLock].
  ///
  /// ```java
  /// class Account {
  ///   final ReentrantLock guard = lock("account");
  ///   long balance = 100;
  ///
  ///   boolean withdraw(long amount) {
  ///     guard.lock();
  ///     try {
  ///       boolean enough = balance >= amount;
  ///       balance -= enough ? amount : 0;
  ///       return enough;
  ///     } finally {
  ///       guard.unlock();
  ///     }
  ///   }
  /// }
  ///
  /// var amounts = longs().atLeast(1).atMost(100);
  /// forAll(steps(Account::new)
  ///         .step("withdraw", amounts, (account, amount) -> record(account.withdraw(amount))))
  ///     .threads(2)
  ///     .check();
  /// ```
  public static java.util.concurrent.locks.ReentrantLock lock(String name) {
    return new ScheduledLock(name);
  }

  // ---- inside the check

  /// What this step saw, `record(account.withdraw(amount))`: on threads, the steps one at a time
  /// must give the same answer in some order. Anywhere else it does nothing.
  ///
  /// ```java
  /// class Tickets {
  ///   private long sold;
  ///
  ///   synchronized long sell() {
  ///     return ++sold;
  ///   }
  /// }
  ///
  /// forAll(steps(Tickets::new).step("sell", tickets -> record(tickets.sell())))
  ///     .threads(2)
  ///     .check();
  /// ```
  public static void record(@Nullable Object value) {
    Recorded.give(value);
  }

  /// Skips this try unless `condition` holds: it neither passes nor fails.
  ///
  /// ```java
  /// forAll(integers(), integers()).check((dividend, divisor) -> {
  ///   assume(divisor != 0);
  ///   assertEquals(dividend, dividend / divisor * divisor + dividend % divisor);
  /// });
  /// ```
  public static void assume(boolean condition) {
    if (!condition) {
      throw new Source.Rejected("assume()", "an assumption rejected the input");
    }
  }

  /// Counts this try under `label` if `condition` holds; a passing run prints the shares.
  ///
  /// ```java
  /// forAll(lists(integers())).check(xs -> {
  ///   classify(xs.isEmpty(), "empty");
  ///   assertEquals(xs, List.copyOf(xs));
  /// });
  /// ```
  public static void classify(boolean condition, String label) {
    var labels = Runner.LABELS.get();
    if (labels != null) {
      labels.merge(label, condition, Boolean::logicalOr);
    }
  }

  /// Counts this try under `label` if `condition` holds, as [#classify] does, and fails the run
  /// when fewer than `percent` of its tries hold it: `require(10, basket.size() >= 20, "a full
  /// basket")`. It fails only when the tries make sure the share is lower, and draws more tries, up
  /// to 16 times as many, while they don't.
  ///
  /// ```java
  /// forAll(lists(integers())).check(xs -> {
  ///   require(10, !xs.isEmpty(), "not empty");
  ///   assertEquals(xs, List.copyOf(xs));
  /// });
  /// ```
  public static void require(double percent, boolean condition, String label) {
    if (!(percent > 0 && percent <= 100)) {
      throw new IllegalArgumentException(
          "require() needs a percent above 0 and at most 100, not " + percent);
    }
    classify(condition, label);
    var required = Runner.REQUIRED.get();
    if (required != null) {
      var before = required.putIfAbsent(label, percent);
      if (before != null && before != percent) {
        throw new IllegalArgumentException(
            Plain.format(
                "require() asked for \"%s\" at %s%% and at %s%%: one share for each label",
                label, before, percent));
      }
    }
  }

  /// Scores this try, for the run to climb toward higher scores: `target(basket.total())`. After
  /// the first quarter of the tries, each changes the best-scoring try so far, one to three choices
  /// at a time, keeping what scores higher, so a failure that random tries rarely reach, at the
  /// high end of a score, can be found.
  ///
  /// ```java
  /// forAll(lists(doubles().atLeast(0).atMost(100))).check(prices -> {
  ///   double total = prices.stream().mapToDouble(Double::doubleValue).sum();
  ///   target(total);
  ///   assertTrue(total <= 100 * prices.size());
  /// });
  /// ```
  public static void target(double score) {
    target(score, "");
  }

  /// [#target(double)] for a whole-number score, such as a total in cents.
  public static void target(long score) {
    target((double) score, "");
  }

  /// [#target(double, String)] for a whole-number score.
  public static void target(long score, String label) {
    target((double) score, label);
  }

  /// [#target(double)], for one of several scores a property climbs, each by its label.
  public static void target(double score, String label) {
    if (Double.isNaN(score)) {
      throw new IllegalArgumentException("target() needs a score, not NaN");
    }
    var scores = Runner.TARGETS.get();
    if (scores != null) {
      scores.merge(label, score, Math::max);
    }
  }

  // ---- domains

  /// Every `int`; bound it with `.atLeast(n)`, `.atMost(n)` and the like.
  ///
  /// ```java
  /// forAll(integers().atLeast(1).atMost(12)).check(month -> assertNotNull(Month.of(month)));
  /// ```
  public static IntegerDomain integers() {
    return new IntegerDomain(Integer.MIN_VALUE, Integer.MAX_VALUE);
  }

  /// Every `long`.
  public static LongDomain longs() {
    return new LongDomain(Long.MIN_VALUE, Long.MAX_VALUE);
  }

  /// Every `double`, `NaN` and the infinities among them; `.finite()` drops those.
  ///
  /// ```java
  /// forAll(doubles().finite()).check(price -> assertTrue(Math.abs(price) >= 0));
  /// ```
  public static DoubleDomain doubles() {
    return DoubleDomain.all();
  }

  /// Calendar dates, in 1 January 1900 to 31 December 2100 unless bounded, about one try in five a
  /// calendar edge: `dates().atLeast(LocalDate.of(2026, 1, 1)).excluding(SATURDAY, SUNDAY)`. A
  /// counterexample shrinks toward Monday 1 January 2001, or the allowed day nearest it.
  ///
  /// ```java
  /// forAll(dates().atLeast(LocalDate.of(2026, 1, 1)))
  ///     .check(day -> assertTrue(day.getYear() >= 2026));
  /// ```
  public static DateDomain dates() {
    return DateDomain.all();
  }

  /// Times of day, whole seconds most tries and a fraction of a second one try in 8:
  /// `times().atLeast(LocalTime.of(9, 0)).every(Duration.ofMinutes(15))`. A counterexample shrinks
  /// toward midnight.
  ///
  /// ```java
  /// var opens = LocalTime.of(9, 0);
  /// forAll(times().atLeast(opens).atMost(LocalTime.of(17, 0)))
  ///     .check(time -> assertFalse(time.isBefore(opens)));
  /// ```
  public static TimeDomain times() {
    return TimeDomain.all();
  }

  /// Dates with times and no zone: a date as [#dates()] draws it, then a time on it. A
  /// counterexample shrinks toward 2001-01-01T00:00.
  ///
  /// ```java
  /// forAll(dateTimes())
  ///     .check(moment -> assertEquals(moment, LocalDateTime.parse(moment.toString())));
  /// ```
  public static DateTimeDomain dateTimes() {
    return DateTimeDomain.all();
  }

  /// Moments in UTC, in the dates' window. A counterexample shrinks toward 2001-01-01T00:00:00Z.
  ///
  /// ```java
  /// forAll(instants()).check(instant -> assertEquals(instant, Instant.parse(instant.toString())));
  /// ```
  public static InstantDomain instants() {
    return InstantDomain.all();
  }

  /// Signed lengths of time, edges at zero, a nanosecond, a second, 23 hours, a day and 25 hours,
  /// either way. A counterexample shrinks toward zero.
  ///
  /// ```java
  /// forAll(durations()).check(length -> assertEquals(length, Duration.parse(length.toString())));
  /// ```
  public static DurationDomain durations() {
    return DurationDomain.all();
  }

  /// Fixed offsets from UTC, in whole minutes from -18:00 to +18:00, edges at half and quarter
  /// hours and the extremes. A counterexample shrinks toward UTC.
  ///
  /// ```java
  /// forAll(offsets()).check(offset -> assertEquals(offset, ZoneOffset.of(offset.getId())));
  /// ```
  public static Domain<java.time.ZoneOffset> offsets() {
    return new OffsetDomain();
  }

  /// Region zones from a fixed list, UTC first: zones with summer time, ones that aren't a whole
  /// hour from UTC, and ones whose rules changed lately. In `.inZones(zones())`, a zone's
  /// transitions are edges, and a failure names the tz database's version. A counterexample shrinks
  /// toward UTC.
  ///
  /// ```java
  /// forAll(zones()).check(zone -> assertEquals(zone, ZoneId.of(zone.getId())));
  /// ```
  public static Domain<java.time.ZoneId> zones() {
    return new ZoneDomain();
  }

  /// Text that looks like a number, for code that parses one: a whole number in decimal, `-` before
  /// a negative, then, one try in 4, a point and one to three digits. One try in 8 it's an edge
  /// instead, where parsers disagree: `-`, `+`, `.`, `1.`, `.5`, `-0`, `00`, `1e5`, `0x1F`,
  /// `0X80000000`, `1L`, `NaN`, `Infinity`, `" 1 "`, `1_000`, Arabic-Indic digits, a fullwidth
  /// digit and `²`. A counterexample shrinks toward `0`, and an edge no plain path draws toward
  /// `-`. Provisional: the edges may grow.
  ///
  /// ```java
  /// forAll(numerals().filter(text -> text.matches("0|-?[1-9][0-9]{0,17}")))
  ///     .check(text -> assertEquals(text, Long.toString(Long.parseLong(text))));
  /// ```
  public static Domain<String> numerals() {
    return new NumeralDomain();
  }

  /// Path text that must be safe on every system, [PathProfile#PORTABLE]'s: see
  /// [#paths(PathProfile)]. Provisional: a minor release may change what's drawn.
  ///
  /// ```java
  /// forAll(paths()).check(path -> assertFalse(path.isBlank()));
  /// ```
  public static Domain<String> paths() {
    return paths(PathProfile.PORTABLE);
  }

  /// Path text under `profile`'s rules, `paths(PathProfile.WINDOWS)`: one to five names joined by
  /// its separator, each an ordinary name or, one in four, a hostile one, such as `..`, `.Git`,
  /// `git~1`, `CON.txt`, `a.` or a name past 255 characters; one try in 8, a path that broke a real
  /// tool, such as `.Git/config`. Text, not a `Path`: `Path.of` refuses some of these names on
  /// Windows, and the bugs are in code that takes untrusted text. A counterexample shrinks toward
  /// `a`. Provisional: which system's rules count is contested, so a minor release may change what
  /// it draws.
  ///
  /// ```java
  /// forAll(paths(PathProfile.WINDOWS)).check(path -> assertFalse(path.isEmpty()));
  /// ```
  public static Domain<String> paths(PathProfile profile) {
    return new PathDomain(Objects.requireNonNull(profile));
  }

  /// Luhn numbers, 12 to 19 digits as a payment card's, the last the Luhn check digit of the rest.
  /// `.mistyped()` gives ones a digit off. A counterexample shrinks toward 12 digits of zeros.
  ///
  /// ```java
  /// forAll(luhnNumbers())
  ///     .check(number -> assertTrue(number.chars().allMatch(Character::isDigit)));
  /// ```
  public static IdentifierDomain luhnNumbers() {
    return new IdentifierDomain(Identifier.LUHN, false);
  }

  /// IBANs from countries whose account numbers carry no check of their own, their two check digits
  /// by ISO 13616's mod 97, with no spaces. `.mistyped()` gives ones a character off. A
  /// counterexample shrinks to the country with the fewest characters to draw,
  /// `NL54AAAA0000000000`, unless it lowers to German first: shrinking raises a choice only as one
  /// before it drops, and the country comes first, so that one stops at `DE36000000000000000000`.
  ///
  /// ```java
  /// forAll(ibans()).check(iban -> assertTrue(iban.matches("[A-Z]{2}[0-9]{2}[A-Z0-9]+")));
  /// ```
  public static IdentifierDomain ibans() {
    return new IdentifierDomain(Identifier.IBAN, false);
  }

  /// ISINs: a country, nine letters or digits, then the Luhn check digit of the whole, letters as
  /// numbers. `.mistyped()` gives ones a character off.
  ///
  /// ```java
  /// forAll(isins()).check(isin -> assertEquals(12, isin.length()));
  /// ```
  public static IdentifierDomain isins() {
    return new IdentifierDomain(Identifier.ISIN, false);
  }

  /// ISBN-13s, 978 or 979 then nine digits and the check digit, digits weighted 1 and 3, with no
  /// hyphens. `.mistyped()` gives ones a digit off.
  ///
  /// ```java
  /// forAll(isbns()).check(isbn -> assertTrue(isbn.startsWith("978") || isbn.startsWith("979")));
  /// ```
  public static IdentifierDomain isbns() {
    return new IdentifierDomain(Identifier.ISBN, false);
  }

  /// Exact decimals: a scale up to `.places(n)`'s most, 10 unless said, then an unscaled value in
  /// 64 bits. A counterexample shrinks toward fewer places, then toward zero.
  ///
  /// ```java
  /// forAll(decimals().places(2)).check(amount -> assertTrue(amount.scale() <= 2));
  /// ```
  public static DecimalDomain decimals() {
    return DecimalDomain.all();
  }

  /// UUIDs of version 4 and 7, valid by construction, the nil and max UUIDs as edges. A
  /// counterexample shrinks toward `00000000-0000-4000-8000-000000000000`.
  ///
  /// ```java
  /// forAll(uuids()).check(id -> assertEquals(id, UUID.fromString(id.toString())));
  /// ```
  public static Domain<java.util.UUID> uuids() {
    return new UuidDomain();
  }

  /// Every `float`, by `doubles()`'s laws in its own range, `NaN`, the infinities, `-0.0f` and the
  /// smallest subnormal among them; `.finite()` drops those.
  ///
  /// ```java
  /// forAll(floats().finite())
  ///     .check(ratio -> assertEquals(ratio, Float.parseFloat(Float.toString(ratio))));
  /// ```
  public static FloatDomain floats() {
    return FloatDomain.all();
  }

  /// Byte strings, `byte[]`, each byte 0x00 the simplest; empty, all zero and all 0xFF as edges:
  /// `bytes().ofSize(atMost(64)).inBase64()`.
  ///
  /// ```java
  /// forAll(bytes().ofSize(atMost(64))).check(data -> assertArrayEquals(
  ///     data, Base64.getDecoder().decode(Base64.getEncoder().encode(data))));
  /// ```
  public static BytesDomain bytes() {
    return new BytesDomain(0, SizedDomain.MAX, Double.NaN);
  }

  /// Integers of any size, -2^127 to 2^127-1 unless bounded, written as 64-bit choices:
  /// `bigIntegers().atLeast(BigInteger.ZERO)`. A counterexample shrinks toward 0.
  ///
  /// ```java
  /// forAll(bigIntegers())
  ///     .check(number -> assertEquals(number, new BigInteger(number.toString())));
  /// ```
  public static BigIntegerDomain bigIntegers() {
    return BigIntegerDomain.all();
  }

  /// `false`, then `true`, each as likely.
  ///
  /// ```java
  /// forAll(booleans(), booleans())
  ///     .check((left, right) -> assertEquals(!(left && right), !left || !right));
  /// ```
  public static Domain<Boolean> booleans() {
    return Domain.of("booleans", source -> source.flag(0.5));
  }

  /// Strings of any code points; `.ofLength(…)` bounds them.
  ///
  /// ```java
  /// forAll(strings().ofLength(atMost(10)))
  ///     .check(text -> assertTrue(text.codePointCount(0, text.length()) <= 10));
  /// ```
  public static StringDomain strings() {
    return new StringDomain(0, StringDomain.MAX);
  }

  /// The digits `0` to `9`, an alphabet for `strings().from(…)`.
  public static final String DIGITS = "0123456789";

  /// The digits, then `a` to `f`, then `A` to `F`: hex in either case.
  public static final String HEX_DIGITS = "0123456789abcdefABCDEF";

  /// The ASCII letters `a` to `z`.
  public static final String LOWERCASE = "abcdefghijklmnopqrstuvwxyz";

  /// The ASCII letters `A` to `Z`.
  public static final String UPPERCASE = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";

  /// [#LOWERCASE], then [#UPPERCASE].
  public static final String LETTERS = LOWERCASE + UPPERCASE;

  /// [#LETTERS], then [#DIGITS].
  public static final String ALPHANUMERIC = LETTERS + DIGITS;

  /// The 95 printable ASCII characters, in the order `strings()` ranks them: the letters, the
  /// digits, the space, then the punctuation.
  public static final String PRINTABLE_ASCII = StringDomain.ASCII;

  /// ASCII whitespace, the space first: the space, tab, line feed, carriage return, vertical tab
  /// and form feed.
  public static final String WHITESPACE = " \t\n\r\u000B\f";

  /// Lists of values drawn from `elements`, shortest first: `lists(integers()).ofSize(atMost(5))`.
  ///
  /// ```java
  /// forAll(lists(integers()).ofSize(atMost(5))).check(xs -> assertTrue(xs.size() <= 5));
  /// ```
  public static <T> ListDomain<T> lists(Domain<T> elements) {
    return new ListDomain<>(Objects.requireNonNull(elements), 0, SizedDomain.MAX, Double.NaN);
  }

  /// Sets of distinct values drawn from `elements`, smallest first.
  ///
  /// ```java
  /// forAll(sets(integers())).check(numbers -> assertEquals(numbers, new HashSet<>(numbers)));
  /// ```
  public static <T> SetDomain<T> sets(Domain<T> elements) {
    return new SetDomain<>(Objects.requireNonNull(elements), 0, SizedDomain.MAX, Double.NaN);
  }

  /// Maps of distinct keys drawn from `keys`, each to a value from `values`.
  ///
  /// ```java
  /// forAll(maps(strings(), integers()))
  ///     .check(prices -> assertEquals(prices.size(), prices.keySet().size()));
  /// ```
  public static <K, V> MapDomain<K, V> maps(Domain<K> keys, Domain<V> values) {
    return new MapDomain<>(
        Objects.requireNonNull(keys),
        Objects.requireNonNull(values),
        0,
        SizedDomain.MAX,
        Double.NaN);
  }

  /// Empty first, then a value.
  ///
  /// ```java
  /// forAll(optionals(integers()))
  ///     .check(maybe -> assertEquals(maybe.isEmpty(), maybe.map(value -> false).orElse(true)));
  /// ```
  public static <T> Domain<Optional<T>> optionals(Domain<T> values) {
    Objects.requireNonNull(values);
    return Domain.of(
        "optionals(" + values.shape() + ")",
        source -> {
          int span = source.open(Spans.Label.OPTIONAL);
          var value = source.flag(0.75) ? Optional.of(source.draw(values)) : Optional.<T>empty();
          source.close(span);
          return value;
        });
  }

  /// One of `values`, the first the simplest.
  ///
  /// ```java
  /// forAll(elements("BUY", "SELL"))
  ///     .check(side -> assertTrue(Set.of("BUY", "SELL").contains(side)));
  /// ```
  @SafeVarargs
  public static <T> Domain<T> elements(T... values) {
    // Read one by one: handing the array to any other method is what -Xlint:varargs warns of.
    List<T> each = new ArrayList<>(values.length);
    for (T value : values) {
      each.add(value);
    }
    return elements(each);
  }

  /// One of `values`, each as likely, so a value given twice is drawn twice as often; the first the
  /// simplest.
  public static <T> Domain<T> elements(Collection<? extends T> values) {
    List<T> copy = List.copyOf(values);
    if (copy.isEmpty()) {
      throw new IllegalArgumentException("elements() needs at least one value");
    }
    return new Elements<>(copy);
  }

  /// A value from one of `domains`, each as likely unless [weighted][#weighted]; the first the
  /// simplest.
  ///
  /// ```java
  /// forAll(oneOf(integers().atMost(-1), integers().atLeast(1)))
  ///     .check(nonZero -> assertTrue(nonZero != 0));
  /// ```
  @SafeVarargs
  public static <T> Domain<T> oneOf(Domain<? extends T>... domains) {
    // Read one by one, as in elements(T...).
    List<Domain<? extends T>> each = new ArrayList<>(domains.length);
    for (Domain<? extends T> domain : domains) {
      each.add(Objects.requireNonNull(domain));
    }
    List<Domain<? extends T>> copy = List.copyOf(each);
    if (copy.isEmpty()) {
      throw new IllegalArgumentException("oneOf() needs at least one domain");
    }
    long[] upTo = copy.stream().mapToLong(Weighted::of).toArray();
    Arrays.parallelPrefix(upTo, Long::sum);
    long whole = upTo[upTo.length - 1];
    return Domain.of(
        "oneOf(" + String.join(",", copy.stream().map(Domain::shape).toList()) + ")",
        copy.stream().mapToInt(Domain::cases).sum(),
        source -> {
          int span = source.open(Spans.Label.VARIANT);
          T value =
              source.draw(
                  copy.get(
                      part(upTo, source.swarm().pick(upTo.length, whole, at -> weight(upTo, at)))));
          source.close(span);
          return value;
        });
  }

  /// What the part at `at` weighs, by each part's running total of weight.
  private static long weight(long[] upTo, int at) {
    return at == 0 ? upTo[0] : upTo[at] - upTo[at - 1];
  }

  /// Which part a pick in `[0, total)` falls in, by each part's running total of weight.
  private static int part(long[] upTo, long pick) {
    int at = 0;
    while (pick >= upTo[at]) {
      at++;
    }
    return at;
  }

  /// `domain`, weighing `weight` in a [#oneOf]: `oneOf(weighted(3, elements(BUY)), elements(SELL))`
  /// draws `BUY` three times in four. A part without a weight weighs 1. The first part is still the
  /// simplest, what a counterexample shrinks to.
  ///
  /// ```java
  /// forAll(oneOf(weighted(3, elements("BUY")), elements("SELL")))
  ///     .check(side -> assertFalse(side.isEmpty()));
  /// ```
  public static <T> Domain<T> weighted(int weight, Domain<T> domain) {
    return new Weighted<>(weight, Objects.requireNonNull(domain));
  }

  // ---- values that hold values like themselves

  /// A value that may hold others like it, as JSON, folders and expressions do: one from `leaf`, or
  /// one from the domain `inner` makes out of the branches it's handed. It shrinks toward a leaf,
  /// and a branch toward one inside it. At most four branches are nested, so every draw ends.
  ///
  /// `inner` is called as the domain is made, not for each value drawn.
  ///
  /// ```java
  /// interface Expr {}
  /// record Num(int value) implements Expr {}
  /// record Add(Expr left, Expr right) implements Expr {}
  ///
  /// Domain<Expr> numbers = integers().map(Num::new);
  /// forAll(recursive(numbers, inner -> domain(inner, inner, Add::new)))
  ///     .check(expr -> assertFalse(expr.toString().isEmpty()));
  /// ```
  public static <T> Domain<T> recursive(
      Domain<T> leaf, Function<Domain<T>, ? extends Domain<T>> inner) {
    return Recursive.of(leaf, inner);
  }

  /// A value whose branches are each told what they may be: how high a balanced tree still is, or
  /// which keys are left. `branch` makes the domain for what it's told, `top` first, and draws each
  /// branch inside from `inner.apply(next)`. What it's told has to end it, as a height of 0 does.
  ///
  /// ```java
  /// record Tree(int height, List<Tree> branches) {}
  ///
  /// Domain<Tree> trees = recursive(3, (height, inner) -> domain(source -> {
  ///   var branch = inner.apply(height - 1);
  ///   var branches = height == 0 ? List.<Tree>of() : source.draw(lists(branch).ofSize(2));
  ///   return new Tree(height, branches);
  /// }));
  /// forAll(trees)
  ///     .check(tree -> assertTrue(tree.branches().size() == (tree.height() == 0 ? 0 : 2)));
  /// ```
  public static <S, T> Domain<T> recursive(
      S top, BiFunction<S, Function<S, Domain<T>>, ? extends Domain<T>> branch) {
    return Recursive.from(top, branch);
  }

  // ---- your own domains, named: draw each value from the source

  /// A domain written as a lambda: `domain(source -> new Trade(source.draw(symbols()),
  /// source.draw(quantities()), source.draw(sides())))`. Values are drawn in the order written.
  /// Prefer the combined form below when the value is a constructor's arguments, in order.
  ///
  /// ```java
  /// record Trade(String symbol, int quantity) {}
  ///
  /// forAll(domain(source -> new Trade(
  ///         source.draw(elements("ACME", "INIT")), source.draw(integers().atLeast(1)))))
  ///     .check(trade -> assertTrue(trade.quantity() >= 1));
  /// ```
  public static <T> Domain<T> domain(Function<Source, ? extends T> body) {
    Objects.requireNonNull(body);
    return Domain.of("domain(source)", body::apply);
  }

  // ---- your own domains, combined: up to six, then make the value from theirs

  /// A value made from one drawn from each domain, in order: `domain(symbols(), quantities(),
  /// sides(), Trade::new)`. Past six, combine records.
  public static <A, R> Domain<R> domain(Domain<A> a, Make1<A, R> make) {
    Objects.requireNonNull(a);
    Objects.requireNonNull(make);
    return Domain.record(
        shapes("domain", a), source -> make.make(source.draw(Spans.Label.FIELD, a)));
  }

  /// A domain of values made from one drawn from each domain in turn, by `make`: `domain(symbols(),
  /// quantities(), Trade::new)`. It shrinks as its parts do.
  ///
  /// ```java
  /// record Trade(String symbol, int quantity) {}
  ///
  /// forAll(domain(elements("ACME", "INIT"), integers().atLeast(1), Trade::new))
  ///     .check(trade -> assertTrue(trade.quantity() >= 1));
  /// ```
  public static <A, B, R> Domain<R> domain(Domain<A> a, Domain<B> b, Make2<A, B, R> make) {
    Objects.requireNonNull(a);
    Objects.requireNonNull(b);
    Objects.requireNonNull(make);
    return Domain.record(
        shapes("domain", a, b),
        source -> make.make(source.draw(Spans.Label.FIELD, a), source.draw(Spans.Label.FIELD, b)));
  }

  /// A domain of values made from one drawn from each domain in turn, by `make`: `domain(symbols(),
  /// quantities(), Trade::new)`. It shrinks as its parts do.
  public static <A, B, C, R> Domain<R> domain(
      Domain<A> a, Domain<B> b, Domain<C> c, Make3<A, B, C, R> make) {
    Objects.requireNonNull(a);
    Objects.requireNonNull(b);
    Objects.requireNonNull(c);
    Objects.requireNonNull(make);
    return Domain.record(
        shapes("domain", a, b, c),
        source ->
            make.make(
                source.draw(Spans.Label.FIELD, a),
                source.draw(Spans.Label.FIELD, b),
                source.draw(Spans.Label.FIELD, c)));
  }

  /// A domain of values made from one drawn from each domain in turn, by `make`: `domain(symbols(),
  /// quantities(), Trade::new)`. It shrinks as its parts do.
  public static <A, B, C, D, R> Domain<R> domain(
      Domain<A> a, Domain<B> b, Domain<C> c, Domain<D> d, Make4<A, B, C, D, R> make) {
    Objects.requireNonNull(a);
    Objects.requireNonNull(b);
    Objects.requireNonNull(c);
    Objects.requireNonNull(d);
    Objects.requireNonNull(make);
    return Domain.record(
        shapes("domain", a, b, c, d),
        source ->
            make.make(
                source.draw(Spans.Label.FIELD, a),
                source.draw(Spans.Label.FIELD, b),
                source.draw(Spans.Label.FIELD, c),
                source.draw(Spans.Label.FIELD, d)));
  }

  /// A domain of values made from one drawn from each domain in turn, by `make`: `domain(symbols(),
  /// quantities(), Trade::new)`. It shrinks as its parts do.
  public static <A, B, C, D, E, R> Domain<R> domain(
      Domain<A> a,
      Domain<B> b,
      Domain<C> c,
      Domain<D> d,
      Domain<E> e,
      Make5<A, B, C, D, E, R> make) {
    Objects.requireNonNull(a);
    Objects.requireNonNull(b);
    Objects.requireNonNull(c);
    Objects.requireNonNull(d);
    Objects.requireNonNull(e);
    Objects.requireNonNull(make);
    return Domain.record(
        shapes("domain", a, b, c, d, e),
        source ->
            make.make(
                source.draw(Spans.Label.FIELD, a),
                source.draw(Spans.Label.FIELD, b),
                source.draw(Spans.Label.FIELD, c),
                source.draw(Spans.Label.FIELD, d),
                source.draw(Spans.Label.FIELD, e)));
  }

  /// A domain of values made from one drawn from each domain in turn, by `make`: `domain(symbols(),
  /// quantities(), Trade::new)`. It shrinks as its parts do.
  public static <A, B, C, D, E, F, R> Domain<R> domain(
      Domain<A> a,
      Domain<B> b,
      Domain<C> c,
      Domain<D> d,
      Domain<E> e,
      Domain<F> f,
      Make6<A, B, C, D, E, F, R> make) {
    Objects.requireNonNull(a);
    Objects.requireNonNull(b);
    Objects.requireNonNull(c);
    Objects.requireNonNull(d);
    Objects.requireNonNull(e);
    Objects.requireNonNull(f);
    Objects.requireNonNull(make);
    return Domain.record(
        shapes("domain", a, b, c, d, e, f),
        source ->
            make.make(
                source.draw(Spans.Label.FIELD, a),
                source.draw(Spans.Label.FIELD, b),
                source.draw(Spans.Label.FIELD, c),
                source.draw(Spans.Label.FIELD, d),
                source.draw(Spans.Label.FIELD, e),
                source.draw(Spans.Label.FIELD, f)));
  }

  /// `domain(integers[0,9],strings[0,100])`: a combined domain's shape, from its parts'.
  static String shapes(String name, Domain<?>... parts) {
    return name
        + "("
        + String.join(",", java.util.Arrays.stream(parts).map(Domain::shape).toList())
        + ")";
  }

  /// Makes a value from 1 drawn value: a constructor or a method, as `Trade::new`.
  @FunctionalInterface
  public interface Make1<A, R> {
    /// Makes the value from the one drawn.
    R make(A a);
  }

  /// Makes a value from 2 drawn values: a constructor or a method, as `Trade::new`.
  @FunctionalInterface
  public interface Make2<A, B, R> {
    /// Makes the value from the two drawn, in order.
    R make(A a, B b);
  }

  /// Makes a value from 3 drawn values: a constructor or a method, as `Trade::new`.
  @FunctionalInterface
  public interface Make3<A, B, C, R> {
    /// Makes the value from the three drawn, in order.
    R make(A a, B b, C c);
  }

  /// Makes a value from 4 drawn values: a constructor or a method, as `Trade::new`.
  @FunctionalInterface
  public interface Make4<A, B, C, D, R> {
    /// Makes the value from the four drawn, in order.
    R make(A a, B b, C c, D d);
  }

  /// Makes a value from 5 drawn values: a constructor or a method, as `Trade::new`.
  @FunctionalInterface
  public interface Make5<A, B, C, D, E, R> {
    /// Makes the value from the five drawn, in order.
    R make(A a, B b, C c, D d, E e);
  }

  /// Makes a value from 6 drawn values: a constructor or a method, as `Trade::new`.
  @FunctionalInterface
  public interface Make6<A, B, C, D, E, F, R> {
    /// Makes the value from the six drawn, in order.
    R make(A a, B b, C c, D d, E e, F f);
  }

  /// A domain found from the type: primitives, strings, enums, records component by component, and
  /// sealed types as one of the subtypes they permit. `.with(Trade::quantity, …)` gives a component
  /// a domain of its own.
  ///
  /// ```java
  /// record Point(int x, int y) {}
  ///
  /// forAll(any(Point.class)).check(point -> assertEquals(point, new Point(point.x(), point.y())));
  /// ```
  public static <T> AnyDomain<T> any(Class<T> type) {
    return new AnyDomain<>(Objects.requireNonNull(type));
  }
}
