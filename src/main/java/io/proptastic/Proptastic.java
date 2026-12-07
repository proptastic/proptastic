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
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Everything a property says, behind one static import: {@code import static
 * io.proptastic.Proptastic.*;}. Size bounds have their own: {@code import static
 * io.proptastic.bounds.Bounds.*;}.
 *
 * <pre>{@code
 * @Test void sortKeepsSize() {
 *     forAll(lists(integers()))
 *         .example(List.of(0, 0))
 *         .check(xs -> assertEquals(xs.size(), sort(xs).size()));
 * }
 * }</pre>
 */
public final class Proptastic {
  private Proptastic() {}

  // ---- start a property: one draw per domain, up to six; past that, draw a record

  /**
   * A property of one value drawn from {@code a}: {@code forAll(lists(integers())).check(xs -> …)}.
   * Its examples, settings and {@code check} follow it.
   */
  public static <A> Property1<A> forAll(Domain<A> a) {
    return new Property1<>(a);
  }

  /**
   * A property of two values, one drawn from each domain in turn, which {@code check} takes in the
   * same order: {@code forAll(balances(), amounts()).check((balance, amount) -> …)}.
   */
  public static <A, B> Property2<A, B> forAll(Domain<A> a, Domain<B> b) {
    return new Property2<>(a, b);
  }

  /**
   * A property of three values, one drawn from each domain in turn, which {@code check} takes in
   * the same order: {@code forAll(balances(), amounts()).check((balance, amount) -> …)}.
   */
  public static <A, B, C> Property3<A, B, C> forAll(Domain<A> a, Domain<B> b, Domain<C> c) {
    return new Property3<>(a, b, c);
  }

  /**
   * A property of four values, one drawn from each domain in turn, which {@code check} takes in the
   * same order: {@code forAll(balances(), amounts()).check((balance, amount) -> …)}.
   */
  public static <A, B, C, D> Property4<A, B, C, D> forAll(
      Domain<A> a, Domain<B> b, Domain<C> c, Domain<D> d) {
    return new Property4<>(a, b, c, d);
  }

  /**
   * A property of five values, one drawn from each domain in turn, which {@code check} takes in the
   * same order: {@code forAll(balances(), amounts()).check((balance, amount) -> …)}.
   */
  public static <A, B, C, D, E> Property5<A, B, C, D, E> forAll(
      Domain<A> a, Domain<B> b, Domain<C> c, Domain<D> d, Domain<E> e) {
    return new Property5<>(a, b, c, d, e);
  }

  /**
   * A property of six values, one drawn from each domain in turn, which {@code check} takes in the
   * same order: {@code forAll(balances(), amounts()).check((balance, amount) -> …)}.
   */
  public static <A, B, C, D, E, F> Property6<A, B, C, D, E, F> forAll(
      Domain<A> a, Domain<B> b, Domain<C> c, Domain<D> d, Domain<E> e, Domain<F> f) {
    return new Property6<>(a, b, c, d, e, f);
  }

  /** A stateful test: runs of {@code steps}, every invariant checked after each step. */
  public static <S> StatefulProperty<S> forAll(Steps<S> steps) {
    return new StatefulProperty<>(steps.script());
  }

  /**
   * A property whose check is {@code comparator}'s laws over three values {@code domain} draws,
   * {@code a}, {@code b} and {@code c}: {@code orderLaws(versions(), Version.ORDER).check()}, or
   * {@code Comparator.naturalOrder()} for a type's own {@code compareTo}. {@code b} is drawn again
   * from {@code a}'s choices one try in 4, and {@code c} from {@code b}'s, so equal values meet.
   * {@code reflexive}, comparing {@code a} with itself gives 0; {@code antisymmetric}, two values
   * compared both ways give opposite signs or 0 both ways; and {@code transitive}, an order of
   * {@code a}, {@code b} and {@code c} that holds pairwise holds from {@code a} to {@code c}, fail
   * the property, each named in the failure. {@code consistent with equals}, comparing gives 0
   * exactly when the two are equal, only warns: {@code Comparator} only recommends it, and {@code
   * BigDecimal}'s order breaks it on purpose. A failure shrinks the three together (decision 150).
   */
  public static <T> Laws<T> orderLaws(
      Domain<T> domain, java.util.Comparator<? super T> comparator) {
    return Laws.order(domain, comparator);
  }

  /**
   * A property whose check is equality's laws over three values {@code domain} draws, {@code a},
   * {@code b} and {@code c}, drawn as {@link #orderLaws} draws them: {@code
   * equalityLaws(any(Order.class)).check()}. {@code reflexive}, {@code symmetric}, {@code
   * transitive}, {@code hash}, equal values have equal {@code hashCode}s, and {@code null}, {@code
   * a.equals(null)} is false and doesn't throw: each fails the property, named in the failure
   * (decision 151).
   */
  public static <T> Laws<T> equalityLaws(Domain<T> domain) {
    return Laws.equality(domain);
  }

  // ---- models a property follows

  /**
   * A Lean model where models go, {@code models/lean}: {@code lean("Trading")} runs the program
   * Lake built there for it, {@code trading}, its name in lower case with a hyphen between words
   * ({@code TradingDesk} is {@code trading-desk}). {@code PROPTASTIC_MODELS} moves the directory.
   * Build it with {@code lake build} before the tests run.
   */
  public static Model lean(String name) {
    return Model.lean(Settings.models().resolve("lean"), Model.executableFor(name));
  }

  /**
   * A Lean model, the executable Lake built in {@code project}: {@code lean(Path.of("lean"),
   * "trading-oracle")}. Build it with {@code lake build} before the tests run.
   */
  public static Model lean(java.nio.file.Path project, String executable) {
    return Model.lean(project, executable);
  }

  /** A model in any language: an executable that speaks the model protocol, with its arguments. */
  public static Model command(String... command) {
    return Model.command(command);
  }

  /**
   * A model written in Java: {@code main}'s class run as its own process with the tests' Java and
   * class path, its {@code main} calling {@link Model#serve}: {@code java(LeapYearModel.class)}.
   */
  public static Model java(Class<?> main, String... arguments) {
    return Model.java(main, arguments);
  }

  /**
   * A TLA+ spec a stateful test follows, where models go: {@code spec("Reserve", …)} reads the
   * state graph TLC dumped with {@code -dump dot,actionlabels} from {@code models/tla/Reserve.dot},
   * beside {@code Reserve.tla} and the {@code Reserve.cfg} TLC checked it by. Then the state's
   * variables as the spec names them, and whether a state is within the constants TLC checked. The
   * spec must keep a history variable, {@code last}. {@code PROPTASTIC_MODELS} moves the directory.
   * With no graph there, as for a spec too big for one, the spec is followed by TLC traces: each
   * step the runs took is judged by TLC, at {@code Reserve.cfg}'s constants, so the state must give
   * every variable the spec declares.
   */
  public static <S> Spec<S> spec(
      String name,
      Function<S, java.util.Map<String, ?>> variables,
      java.util.function.Predicate<S> withinConstants) {
    var graph = Settings.models().resolve("tla").resolve(name + ".dot");
    return Spec.read(name, graph, variables, withinConstants);
  }

  /**
   * {@link #spec(String, Function, java.util.function.Predicate)}, its graph read from {@code
   * graph} rather than where models go.
   */
  public static <S> Spec<S> spec(
      String name,
      java.nio.file.Path graph,
      Function<S, java.util.Map<String, ?>> variables,
      java.util.function.Predicate<S> withinConstants) {
    return Spec.read(name, graph, variables, withinConstants);
  }

  // ---- stateful tests

  /**
   * Steps to take on a state, each try on a new one from {@code start}: {@code
   * steps(Accounts::new)}, then {@code .step}, {@code .when} and {@code .invariant}.
   */
  public static <S> Steps<S> steps(Supplier<? extends S> start) {
    return new Steps<>(start, false);
  }

  /**
   * Steps as records: each step one value drawn from {@code steps}, such as {@code
   * any(Operation.class)} for a sealed interface of records, taken by {@code apply}. A failure
   * prints each record as source, and its pin replays them: {@code .example(new Deposit("alice",
   * 1L), …)}. A precondition is the record's own: skip the step with {@code assume(…)} in {@code
   * apply}.
   */
  public static <S, T> Steps<S> steps(
      Supplier<? extends S> start, Domain<T> steps, Steps.Step1<S, T> apply) {
    return new Steps<S>(start, true).step("step", steps, apply);
  }

  /**
   * One step for {@code .example(…)} on a stateful test, by its name and its arguments: {@code
   * step("deposit", "alice", 1L)}, as a failure's {@code pin it:} line writes it.
   */
  public static Step step(String name, Object... arguments) {
    return new Step(name, java.util.Arrays.asList(arguments));
  }

  /**
   * Values steps make that later steps use, named for what they are: {@code var accounts =
   * handles("account")}. A step keeps one, {@code accounts.keep(bank.open())}; as a later step's
   * argument, {@code .step("deposit", accounts, amounts(), …)}, they draw one the run kept. A
   * failure prints each by its name and the order it was kept, {@code account1}.
   */
  public static <T> Handles<T> handles(String name) {
    return new Handles<>(name);
  }

  /**
   * A step's argument drawn from a domain the state gives, as it is when the run reaches the step:
   * {@code .step("withdraw", fromState(account -> longs().atLeast(1).atMost(account.balance())),
   * …)}, where {@code assume(amount <= account.balance())} would throw most tries away. The step's
   * precondition is checked first, so the domain can rely on it.
   */
  public static <S, T> Argument<S, T> fromState(Function<S, Domain<T>> domain) {
    return new FromState<>(domain);
  }

  /**
   * The {@code number}th value the handles named {@code name} kept in a run, from 1, as a step's
   * argument in {@code .example(…)}: {@code step("deposit", handle("account", 1), 5L)}, as a
   * failure's {@code pin it:} line writes it. A step whose handle the replay hasn't kept is
   * skipped.
   */
  public static Handle handle(String name, int number) {
    return new Handle(name, number);
  }

  /**
   * The steps taken on one thread before the threads start, first in {@code .example(…)} on steps
   * run on threads, as a failure's {@code pin it:} line writes them: {@code
   * .example(first(step("deposit", 100L)), thread(step("withdraw", 60L)), thread(…))}.
   */
  public static FirstSteps first(Object... steps) {
    return new FirstSteps(java.util.Arrays.asList(steps));
  }

  /**
   * One thread's steps for {@code .example(…)} on steps run on threads, as a failure's {@code pin
   * it:} line writes them: {@code thread(step("withdraw", 60L), step("deposit", 10L))}.
   */
  public static ThreadSteps thread(Object... steps) {
    return new ThreadSteps(java.util.Arrays.asList(steps));
  }

  /**
   * A lock proptastic schedules, named for what it guards, for the state of steps run on threads:
   * {@code new Account(100, lock("account"))}. Where proptastic runs steps on threads, taking it is
   * a point where another thread may run, and a thread that asks for it while another holds it
   * waits; a deadlock is found and named. Anywhere else it's a plain {@link
   * java.util.concurrent.locks.ReentrantLock}.
   */
  public static java.util.concurrent.locks.ReentrantLock lock(String name) {
    return new ScheduledLock(name);
  }

  // ---- inside the check

  /**
   * What this step saw, {@code record(account.withdraw(amount))}: on threads, the steps one at a
   * time must give the same answer in some order. Anywhere else it does nothing.
   */
  public static void record(@Nullable Object value) {
    Recorded.give(value);
  }

  /** Skips this try unless {@code condition} holds: it neither passes nor fails. */
  public static void assume(boolean condition) {
    if (!condition) {
      throw new Source.Rejected("assume()", "an assumption rejected the input");
    }
  }

  /**
   * Counts this try under {@code label} if {@code condition} holds; a passing run prints the
   * shares.
   */
  public static void classify(boolean condition, String label) {
    var labels = Runner.LABELS.get();
    if (labels != null) {
      labels.merge(label, condition, Boolean::logicalOr);
    }
  }

  /**
   * Counts this try under {@code label} if {@code condition} holds, as {@link #classify} does, and
   * fails the run when fewer than {@code percent} of its tries hold it: {@code require(10,
   * basket.size() >= 20, "a full basket")}. It fails only when the tries make sure the share is
   * lower, and draws more tries, up to 16 times as many, while they don't (decision 45).
   */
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

  /**
   * Scores this try, for the run to climb toward higher scores: {@code target(basket.total())}.
   * After the first quarter of the tries, each changes the best-scoring try so far, one to three
   * choices at a time, keeping what scores higher, so a failure that random tries rarely reach, at
   * the high end of a score, can be found (decision 62).
   */
  public static void target(double score) {
    target(score, "");
  }

  /** {@link #target(double)} for a whole-number score, such as a total in cents. */
  public static void target(long score) {
    target((double) score, "");
  }

  /** {@link #target(double, String)} for a whole-number score. */
  public static void target(long score, String label) {
    target((double) score, label);
  }

  /** {@link #target(double)}, for one of several scores a property climbs, each by its label. */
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

  /** Every {@code int}; bound it with {@code .atLeast(n)}, {@code .atMost(n)} and the like. */
  public static IntegerDomain integers() {
    return new IntegerDomain(Integer.MIN_VALUE, Integer.MAX_VALUE);
  }

  /** Every {@code long}. */
  public static LongDomain longs() {
    return new LongDomain(Long.MIN_VALUE, Long.MAX_VALUE);
  }

  /**
   * Every {@code double}, {@code NaN} and the infinities among them; {@code .finite()} drops those.
   */
  public static DoubleDomain doubles() {
    return DoubleDomain.all();
  }

  /**
   * Calendar dates, in 1 January 1900 to 31 December 2100 unless bounded, about one try in five a
   * calendar edge: {@code dates().atLeast(LocalDate.of(2026, 1, 1)).excluding(SATURDAY, SUNDAY)}. A
   * counterexample shrinks toward Monday 1 January 2001, or the allowed day nearest it.
   */
  public static DateDomain dates() {
    return DateDomain.all();
  }

  /**
   * Times of day, whole seconds most tries and a fraction of a second one try in 8: {@code
   * times().atLeast(LocalTime.of(9, 0)).every(Duration.ofMinutes(15))}. A counterexample shrinks
   * toward midnight.
   */
  public static TimeDomain times() {
    return TimeDomain.all();
  }

  /**
   * Dates with times and no zone: a date as {@link #dates()} draws it, then a time on it. A
   * counterexample shrinks toward 2001-01-01T00:00.
   */
  public static DateTimeDomain dateTimes() {
    return DateTimeDomain.all();
  }

  /** Moments in UTC, in the dates' window. A counterexample shrinks toward 2001-01-01T00:00:00Z. */
  public static InstantDomain instants() {
    return InstantDomain.all();
  }

  /**
   * Signed lengths of time, edges at zero, a nanosecond, a second, 23 hours, a day and 25 hours,
   * either way. A counterexample shrinks toward zero.
   */
  public static DurationDomain durations() {
    return DurationDomain.all();
  }

  /**
   * Fixed offsets from UTC, in whole minutes from -18:00 to +18:00, edges at half and quarter hours
   * and the extremes. A counterexample shrinks toward UTC.
   */
  public static Domain<java.time.ZoneOffset> offsets() {
    return new OffsetDomain();
  }

  /**
   * Region zones from a list the contract pins, UTC first: zones with summer time, ones that aren't
   * a whole hour from UTC, and ones whose rules changed lately. In {@code .inZones(zones())}, a
   * zone's transitions are edges, and a failure names the tz database's version. A counterexample
   * shrinks toward UTC.
   */
  public static Domain<java.time.ZoneId> zones() {
    return new ZoneDomain();
  }

  /**
   * Text that looks like a number, for code that parses one: a whole number in decimal, {@code -}
   * before a negative, then, one try in 4, a point and one to three digits. One try in 8 it's an
   * edge instead, where parsers disagree: {@code -}, {@code +}, {@code .}, {@code 1.}, {@code .5},
   * {@code -0}, {@code 00}, {@code 1e5}, {@code 0x1F}, {@code 0X80000000}, {@code 1L}, {@code NaN},
   * {@code Infinity}, {@code " 1 "}, {@code 1_000}, Arabic-Indic digits, a fullwidth digit and
   * {@code ²}. A counterexample shrinks toward {@code 0}, and an edge no plain path draws toward
   * {@code -}. Provisional: the edges may grow (decision 154).
   */
  public static Domain<String> numerals() {
    return new NumeralDomain();
  }

  /**
   * Path text that must be safe on every system, {@link PathProfile#PORTABLE}'s: see {@link
   * #paths(PathProfile)}. Provisional.
   */
  public static Domain<String> paths() {
    return paths(PathProfile.PORTABLE);
  }

  /**
   * Path text under {@code profile}'s rules, {@code paths(PathProfile.WINDOWS)}: one to five names
   * joined by its separator, each an ordinary name or, one in four, a hostile one, such as {@code
   * ..}, {@code .Git}, {@code git~1}, {@code CON.txt}, {@code a.} or a name past 255 characters;
   * one try in 8, a path that broke a real tool, such as {@code .Git/config}. Text, not a {@code
   * Path}: {@code Path.of} refuses some of these names on Windows, and the bugs are in code that
   * takes untrusted text. A counterexample shrinks toward {@code a}. Provisional: which system's
   * rules count is contested, so a minor release may change what it draws.
   */
  public static Domain<String> paths(PathProfile profile) {
    return new PathDomain(Objects.requireNonNull(profile));
  }

  /**
   * Luhn numbers, 12 to 19 digits as a payment card's, the last the Luhn check digit of the rest.
   * {@code .mistyped()} gives ones a digit off. A counterexample shrinks toward 12 digits of zeros.
   */
  public static IdentifierDomain luhnNumbers() {
    return new IdentifierDomain(Identifier.LUHN, false);
  }

  /**
   * IBANs from countries whose account numbers carry no check of their own, their two check digits
   * by ISO 13616's mod 97, with no spaces. {@code .mistyped()} gives ones a character off. A
   * counterexample shrinks to the country with the fewest characters to draw, {@code
   * NL54AAAA0000000000}, unless it lowers to German first: shrinking never raises a choice, so that
   * one stops at {@code DE36000000000000000000}.
   */
  public static IdentifierDomain ibans() {
    return new IdentifierDomain(Identifier.IBAN, false);
  }

  /**
   * ISINs: a country, nine letters or digits, then the Luhn check digit of the whole, letters as
   * numbers. {@code .mistyped()} gives ones a character off.
   */
  public static IdentifierDomain isins() {
    return new IdentifierDomain(Identifier.ISIN, false);
  }

  /**
   * ISBN-13s, 978 or 979 then nine digits and the check digit, digits weighted 1 and 3, with no
   * hyphens. {@code .mistyped()} gives ones a digit off.
   */
  public static IdentifierDomain isbns() {
    return new IdentifierDomain(Identifier.ISBN, false);
  }

  /**
   * Exact decimals: a scale up to {@code .places(n)}'s most, 10 unless said, then an unscaled value
   * in 64 bits. A counterexample shrinks toward fewer places, then toward zero.
   */
  public static DecimalDomain decimals() {
    return DecimalDomain.all();
  }

  /**
   * UUIDs of version 4 and 7, valid by construction, the nil and max UUIDs as edges. A
   * counterexample shrinks toward {@code 00000000-0000-4000-8000-000000000000}.
   */
  public static Domain<java.util.UUID> uuids() {
    return new UuidDomain();
  }

  /**
   * Every {@code float}, by {@code doubles()}'s laws in its own range, {@code NaN}, the infinities,
   * {@code -0.0f} and the smallest subnormal among them; {@code .finite()} drops those.
   */
  public static FloatDomain floats() {
    return FloatDomain.all();
  }

  /**
   * Byte strings, {@code byte[]}, each byte 0x00 the simplest; empty, all zero and all 0xFF as
   * edges: {@code bytes().ofSize(atMost(64)).inBase64()}.
   */
  public static BytesDomain bytes() {
    return new BytesDomain(0, SizedDomain.MAX, Double.NaN);
  }

  /**
   * Integers of any size, -2^127 to 2^127-1 unless bounded, written as 64-bit choices: {@code
   * bigIntegers().atLeast(BigInteger.ZERO)}. A counterexample shrinks toward 0.
   */
  public static BigIntegerDomain bigIntegers() {
    return BigIntegerDomain.all();
  }

  /** {@code false}, then {@code true}, each as likely. */
  public static Domain<Boolean> booleans() {
    return Domain.of("booleans", source -> source.flag(0.5));
  }

  /** Strings of any code points; {@code .ofLength(…)} bounds them. */
  public static StringDomain strings() {
    return new StringDomain(0, StringDomain.MAX);
  }

  /** The digits {@code 0} to {@code 9}, an alphabet for {@code strings().from(…)} (decision 96). */
  public static final String DIGITS = "0123456789";

  /** The digits, then {@code a} to {@code f}, then {@code A} to {@code F}: hex in either case. */
  public static final String HEX_DIGITS = "0123456789abcdefABCDEF";

  /** The ASCII letters {@code a} to {@code z}. */
  public static final String LOWERCASE = "abcdefghijklmnopqrstuvwxyz";

  /** The ASCII letters {@code A} to {@code Z}. */
  public static final String UPPERCASE = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";

  /** {@link #LOWERCASE}, then {@link #UPPERCASE}. */
  public static final String LETTERS = LOWERCASE + UPPERCASE;

  /** {@link #LETTERS}, then {@link #DIGITS}. */
  public static final String ALPHANUMERIC = LETTERS + DIGITS;

  /**
   * The 95 printable ASCII characters, in the order {@code strings()} ranks them: the letters, the
   * digits, the space, then the punctuation.
   */
  public static final String PRINTABLE_ASCII = StringDomain.ASCII;

  /**
   * ASCII whitespace, the space first: the space, tab, line feed, carriage return, vertical tab and
   * form feed.
   */
  public static final String WHITESPACE = " \t\n\r\u000B\f";

  /**
   * Lists of values drawn from {@code elements}, shortest first: {@code
   * lists(integers()).ofSize(atMost(5))}.
   */
  public static <T> ListDomain<T> lists(Domain<T> elements) {
    return new ListDomain<>(Objects.requireNonNull(elements), 0, SizedDomain.MAX, Double.NaN);
  }

  /** Sets of distinct values drawn from {@code elements}, smallest first. */
  public static <T> SetDomain<T> sets(Domain<T> elements) {
    return new SetDomain<>(Objects.requireNonNull(elements), 0, SizedDomain.MAX, Double.NaN);
  }

  /** Maps of distinct keys drawn from {@code keys}, each to a value from {@code values}. */
  public static <K, V> MapDomain<K, V> maps(Domain<K> keys, Domain<V> values) {
    return new MapDomain<>(
        Objects.requireNonNull(keys),
        Objects.requireNonNull(values),
        0,
        SizedDomain.MAX,
        Double.NaN);
  }

  /** Empty first, then a value. */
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

  /** One of {@code values}, the first the simplest. */
  @SafeVarargs
  public static <T> Domain<T> elements(T... values) {
    // Read one by one: handing the array to any other method is what -Xlint:varargs warns of.
    List<T> each = new ArrayList<>(values.length);
    for (T value : values) {
      each.add(value);
    }
    return elements(each);
  }

  /**
   * One of {@code values}, each as likely, so a value given twice is drawn twice as often; the
   * first the simplest.
   */
  public static <T> Domain<T> elements(Collection<? extends T> values) {
    List<T> copy = List.copyOf(values);
    if (copy.isEmpty()) {
      throw new IllegalArgumentException("elements() needs at least one value");
    }
    return new Elements<>(copy);
  }

  /**
   * A value from one of {@code domains}, each as likely unless {@linkplain #weighted weighted}; the
   * first the simplest.
   */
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
    long[] upTo = new long[copy.size()];
    long total = 0;
    for (int at = 0; at < copy.size(); at++) {
      total += Weighted.of(copy.get(at));
      upTo[at] = total;
    }
    long whole = total;
    return Domain.of(
        "oneOf(" + String.join(",", copy.stream().map(Domain::shape).toList()) + ")",
        source -> {
          int span = source.open(Spans.Label.VARIANT);
          T value = source.draw(copy.get(part(upTo, source.even(whole - 1))));
          source.close(span);
          return value;
        });
  }

  /** Which part a pick in {@code [0, total)} falls in, by each part's running total of weight. */
  private static int part(long[] upTo, long pick) {
    int at = 0;
    while (pick >= upTo[at]) {
      at++;
    }
    return at;
  }

  /**
   * {@code domain}, weighing {@code weight} in a {@link #oneOf}: {@code oneOf(weighted(3,
   * elements(BUY)), elements(SELL))} draws {@code BUY} three times in four. A part without a weight
   * weighs 1. The first part is still the simplest, what a counterexample shrinks to.
   */
  public static <T> Domain<T> weighted(int weight, Domain<T> domain) {
    return new Weighted<>(weight, Objects.requireNonNull(domain));
  }

  // ---- your own domains, named: draw each value from the source

  /**
   * A domain written as a lambda: {@code domain(source -> new Trade(source.draw(symbols()),
   * source.draw(quantities()), source.draw(sides())))}. Values are drawn in the order written.
   * Prefer the combined form below when the value is a constructor's arguments, in order.
   */
  public static <T> Domain<T> domain(Function<Source, ? extends T> body) {
    Objects.requireNonNull(body);
    return Domain.of("domain(source)", body::apply);
  }

  // ---- your own domains, combined: up to six, then make the value from theirs

  /**
   * A value made from one drawn from each domain, in order: {@code domain(symbols(), quantities(),
   * sides(), Trade::new)}. Past six, combine records.
   */
  public static <A, R> Domain<R> domain(Domain<A> a, Make1<A, R> make) {
    Objects.requireNonNull(a);
    Objects.requireNonNull(make);
    return Domain.record(
        shapes("domain", a), source -> make.make(source.draw(Spans.Label.FIELD, a)));
  }

  /**
   * A domain of values made from one drawn from each domain in turn, by {@code make}: {@code
   * domain(symbols(), quantities(), Trade::new)}. It shrinks as its parts do.
   */
  public static <A, B, R> Domain<R> domain(Domain<A> a, Domain<B> b, Make2<A, B, R> make) {
    Objects.requireNonNull(a);
    Objects.requireNonNull(b);
    Objects.requireNonNull(make);
    return Domain.record(
        shapes("domain", a, b),
        source -> make.make(source.draw(Spans.Label.FIELD, a), source.draw(Spans.Label.FIELD, b)));
  }

  /**
   * A domain of values made from one drawn from each domain in turn, by {@code make}: {@code
   * domain(symbols(), quantities(), Trade::new)}. It shrinks as its parts do.
   */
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

  /**
   * A domain of values made from one drawn from each domain in turn, by {@code make}: {@code
   * domain(symbols(), quantities(), Trade::new)}. It shrinks as its parts do.
   */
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

  /**
   * A domain of values made from one drawn from each domain in turn, by {@code make}: {@code
   * domain(symbols(), quantities(), Trade::new)}. It shrinks as its parts do.
   */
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

  /**
   * A domain of values made from one drawn from each domain in turn, by {@code make}: {@code
   * domain(symbols(), quantities(), Trade::new)}. It shrinks as its parts do.
   */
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

  /** {@code domain(integers[0,9],strings[0,100])}: a combined domain's shape, from its parts'. */
  static String shapes(String name, Domain<?>... parts) {
    return name
        + "("
        + String.join(",", java.util.Arrays.stream(parts).map(Domain::shape).toList())
        + ")";
  }

  /** Makes a value from 1 drawn value: a constructor or a method, as {@code Trade::new}. */
  @FunctionalInterface
  public interface Make1<A, R> {
    R make(A a);
  }

  /** Makes a value from 2 drawn values: a constructor or a method, as {@code Trade::new}. */
  @FunctionalInterface
  public interface Make2<A, B, R> {
    R make(A a, B b);
  }

  /** Makes a value from 3 drawn values: a constructor or a method, as {@code Trade::new}. */
  @FunctionalInterface
  public interface Make3<A, B, C, R> {
    R make(A a, B b, C c);
  }

  /** Makes a value from 4 drawn values: a constructor or a method, as {@code Trade::new}. */
  @FunctionalInterface
  public interface Make4<A, B, C, D, R> {
    R make(A a, B b, C c, D d);
  }

  /** Makes a value from 5 drawn values: a constructor or a method, as {@code Trade::new}. */
  @FunctionalInterface
  public interface Make5<A, B, C, D, E, R> {
    R make(A a, B b, C c, D d, E e);
  }

  /** Makes a value from 6 drawn values: a constructor or a method, as {@code Trade::new}. */
  @FunctionalInterface
  public interface Make6<A, B, C, D, E, F, R> {
    R make(A a, B b, C c, D d, E e, F f);
  }

  /**
   * A domain found from the type: primitives, strings, enums, records component by component, and
   * sealed types as one of the subtypes they permit. {@code .with(Trade::quantity, …)} gives a
   * component a domain of its own.
   */
  public static <T> AnyDomain<T> any(Class<T> type) {
    return new AnyDomain<>(Objects.requireNonNull(type));
  }
}
