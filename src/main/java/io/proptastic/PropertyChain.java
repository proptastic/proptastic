package io.proptastic;

import io.proptastic.core.Colour;
import io.proptastic.core.HowSure;
import io.proptastic.core.Plain;
import io.proptastic.core.Settings;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import org.jspecify.annotations.Nullable;

/// What every `forAll(…)` chain says besides its examples: `.via`, `.tries` and `.seed`. The typed
/// parts, `.example` and `.check`, are on each arity's class.
public abstract sealed class PropertyChain<S extends PropertyChain<S>>
    permits Property1,
        Property2,
        Property3,
        Property4,
        Property5,
        Property6,
        StatefulProperty,
        ThreadedProperty {
  private final List<Domain<?>> draws;
  private final List<Runner.Example> examples = new ArrayList<>();
  private java.util.OptionalInt tries = java.util.OptionalInt.empty();
  private OptionalLong seed = OptionalLong.empty();
  private boolean exhaustively;
  private boolean ambient;
  private java.util.Optional<String> id = java.util.Optional.empty();
  private final java.util.Map<String, String> unreachable = new java.util.LinkedHashMap<>();
  private final java.util.Map<String, String> allowed = new java.util.LinkedHashMap<>();

  /// Where `forAll(…)` was called, for the manifest's `at`.
  private java.util.Optional<io.proptastic.core.Caller.Place> at =
      io.proptastic.core.Caller.place();

  PropertyChain(Domain<?>... draws) {
    this.draws = List.of(draws);
  }

  @SuppressWarnings("unchecked")
  private S self() {
    return (S) this;
  }

  final S add(Object... values) {
    examples.add(new Runner.Example(values, null));
    return self();
  }

  /// Refuses, saying `why`, an example that isn't `width` values, before any try.
  final void examplesOf(int width, String why) {
    if (examples.stream().anyMatch(example -> example.values().length != width)) {
      throw new IllegalStateException(why);
    }
  }

  /// Where the example before this came from, `.via("issue 123")`: shown if it fails. The
  /// `mutastic:` prefix is kept for counterexamples mutastic proposes.
  ///
  /// ```java
  /// forAll(strings())
  ///     .example("a\tb")
  ///     .via("issue 123")
  ///     .check(text -> assertEquals(text, String.join("\t", text.split("\t", -1))));
  /// ```
  public final S via(String text) {
    if (examples.isEmpty()) {
      throw new IllegalStateException(
          ".via(…) says where an example came from: put it after .example(…)");
    }
    var last = examples.remove(examples.size() - 1);
    examples.add(new Runner.Example(last.values(), text));
    return self();
  }

  /// Random tries after the examples; unless said, 100, or for a stateful property 500 for each
  /// step and at least 1,000. `PROPTASTIC_TRIES` wins.
  ///
  /// ```java
  /// forAll(integers())
  ///     .tries(1_000)
  ///     .check(number -> assertEquals(number, Integer.valueOf(Integer.toString(number))));
  /// ```
  public final S tries(int n) {
    if (n < 0) {
      throw new IllegalArgumentException("tries can't be negative: " + n);
    }
    tries = java.util.OptionalInt.of(n);
    return self();
  }

  /// The tries made when the chain doesn't say: {@value Settings#TRIES_BY_DEFAULT}.
  int triesByDefault() {
    return Settings.TRIES_BY_DEFAULT;
  }

  /// The seed of the random tries, over `PROPTASTIC_SEED`: `.seed(0x5eed)`.
  ///
  /// ```java
  /// forAll(integers())
  ///     .seed(0x5eed)
  ///     .check(number -> assertEquals(number, Integer.valueOf(Integer.toString(number))));
  /// ```
  public final S seed(long n) {
    seed = OptionalLong.of(n);
    return self();
  }

  /// Runs every value the draws can take, once each, in place of random tries, so a pass has
  /// checked them all: `forAll(sides(), booleans()).exhaustively()`. Draws with more than 100,000
  /// values, such as a list, a string or an unbounded number, are refused.
  ///
  /// ```java
  /// forAll(booleans(), booleans())
  ///     .exhaustively()
  ///     .check((left, right) -> assertEquals(left ^ right, right ^ left));
  /// ```
  public final S exhaustively() {
    exhaustively = true;
    return self();
  }

  /// Runs each try under a drawn default locale and time zone, put back after: `Locale.ROOT`,
  /// tr-TR, de-DE, ar or th-TH-u-nu-thai, and a zone from the calendar's, UTC first, drawn after
  /// the property's own draws, so a failure shrinks toward `Locale.ROOT` and UTC and names the ones
  /// it needs. Code that formats, parses or upper-cases with the JVM's defaults then fails here,
  /// not only on a machine set so. The defaults are the JVM's, so every `.ambient()` property takes
  /// one lock, and code on other threads sees them while a try runs: run such tests apart. A pinned
  /// example runs under `Locale.ROOT` and UTC.
  ///
  /// ```java
  /// forAll(doubles().finite())
  ///     .ambient()
  ///     .check(price -> assertEquals(price, Double.valueOf(Double.toString(price))));
  /// ```
  public final S ambient() {
    ambient = true;
    return self();
  }

  /// The property's own name for its corpus, `.id("fields-round-trip")`: without one, the corpus is
  /// keyed on the test's class and method, so renaming or moving the test starts it afresh. With
  /// one, the corpus goes where the property goes. Letters, digits, `.`, `_` and `-`.
  ///
  /// ```java
  /// forAll(strings())
  ///     .id("strings-round-trip")
  ///     .check(text -> assertEquals(text, new String(text.toCharArray())));
  /// ```
  public final S id(String name) {
    if (!name.matches("[A-Za-z0-9._-]+")) {
      throw new IllegalArgumentException(
          "an id is letters, digits, '.', '_' and '-', as a directory name is: " + name);
    }
    id = java.util.Optional.of(name);
    return self();
  }

  /// An outcome of the model the property follows that these draws can't reach, and why: the run
  /// doesn't ask for it, and the reason is printed. It fails if the outcome comes up after all.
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
  /// forAll(steps(Counter::new).step("increment", Counter::increment))
  ///     .unreachable("Reset", "these steps never reset the counter")
  ///     .follows(spec(
  ///         "Counter", counter -> Map.of("i", counter.count), counter -> counter.count <= 8));
  /// ```
  public final S unreachable(String outcome, String reason) {
    unreachable.put(outcome, reason);
    return self();
  }

  /// A health check that's fine for this property, and why: `.allow("filter", "most strings aren't
  /// dates")`. The check isn't made. The checks are `filter`, `large` and `slow`.
  ///
  /// ```java
  /// forAll(strings().filter(text -> text.length() > 3))
  ///     .allow("filter", "most strings drawn are short")
  ///     .check(text -> assertTrue(text.length() > 3));
  /// ```
  public final S allow(String check, String reason) {
    Health.named(check);
    allowed.put(check, reason);
    return self();
  }

  /// Runs the property against `model`: each try's values to the model, and to `answer`, the code's
  /// answer, which must be the one the model allows. Then the floor: every outcome the model names
  /// came up, or is [#unreachable]. A Lean model that can't start skips it, where that's on
  /// (decision 179): no tries, no event, and a line saying why.
  final void follow(Model model, Serializable check, Answering answer) {
    Model.Running started;
    try {
      started = model.start();
    } catch (Model.Unavailable unavailable) {
      ModelSkip.skip(unavailable.line(io.proptastic.core.Caller.find().name()));
      return;
    }
    try (var running = started) {
      followStarted(running, check, answer);
    }
  }

  /// [#follow(Model, Serializable, Answering)], the model started.
  private void followStarted(Model.Running running, Serializable check, Answering answer) {
    var named = running.outcomes.stream().map(Model.Outcome::name).toList();
    unreachable.keySet().stream()
        .filter(outcome -> !named.contains(outcome))
        .findFirst()
        .ifPresent(outcome -> {
          throw new IllegalArgumentException(
              Plain.format(
                  "the model %s has no outcome \"%s\": it has %s", running.name, outcome, named));
        });
    var reached = new Following.Reached();
    var counts = reached.counts();
    var pass = passing(check, values -> Following.oneTry(running, answer, values, reached));
    if (pass.replayed()) {
      return;
    }
    Following.floor(running, counts, unreachable, pass);
    int passed =
        pass.counted(HowSure.Unit.TRIES)
            .with("model", Following.model(running))
            .with("outcomes", Following.outcomes(running, reached, unreachable))
            .write();
    System.out.println(Colour.painted(Following.claim(running, counts, unreachable, passed)));
  }

  /// The code's answer to a try's values, for [#follow].
  @FunctionalInterface
  interface Answering {
    @org.jspecify.annotations.Nullable
    Object answer(Object[] values) throws Throwable;
  }

  /// Gives `other` this chain's tries, if it said any, its seed and id, as `.threads(n)` does;
  /// examples stay, since they're of steps on one thread.
  final <T extends PropertyChain<T>> T settingsTo(T other) {
    if (!examples.isEmpty()) {
      throw new IllegalStateException(
          "put .threads(n) before .example(…): an example of steps on threads is a thread(…)"
              + " for each");
    }
    tries.ifPresent(other::tries);
    if (ambient) {
      other.ambient();
    }
    seed.ifPresent(other::seed);
    id.ifPresent(other::id);
    // the threads' chain is made inside proptastic: it was started where this one was
    ((PropertyChain<?>) other).at = at;
    return other;
  }

  /// The outcomes said to be unreachable, and why.
  final java.util.Map<String, String> unreachable() {
    return java.util.Collections.unmodifiableMap(unreachable);
  }

  /// Whether a random pass over few values hints at [#exhaustively]: a plain property's draws, not
  /// steps, whose runs it hasn't been shown to count.
  boolean hintsExhaustively() {
    return true;
  }

  /// Where the runs of its steps end, when it visits every state in place of random tries.
  @Nullable Places<?> places() {
    return null;
  }

  /// Whether each try runs under a drawn locale and time zone.
  final boolean isAmbient() {
    return ambient;
  }

  /// Runs the property; on a pass, writes its event and says how many random tries it passed.
  final int run(Serializable check, Runner.Body body) {
    return passing(check, body).counted(HowSure.Unit.TRIES).write();
  }

  /// [#run(Serializable, Runner.Body)] over `drawn` in place of the chain's draws.
  final void run(List<Domain<?>> drawn, Serializable check, Runner.Body body) {
    passing(drawn, check, body, null).counted(HowSure.Unit.TRIES).write();
  }

  /// Runs the property; on a pass, the pass, its event left for the caller to finish and write.
  final Runner.Passed passing(Serializable check, Runner.Body body) {
    return passing(check, body, null);
  }

  /// [#passing(Serializable, Runner.Body)], then `later`'s check of the tries.
  final Runner.Passed passing(Serializable check, Runner.Body body, Runner.@Nullable Later later) {
    return passing(draws, check, body, later);
  }

  private Runner.Passed passing(
      List<Domain<?>> drawn, Serializable check, Runner.Body body, Runner.@Nullable Later later) {
    return Runner.check(
        new Runner.Spec(
            drawn,
            List.copyOf(examples),
            tries.orElseGet(this::triesByDefault),
            seed,
            id,
            java.util.Map.copyOf(allowed),
            exhaustively,
            ambient,
            hintsExhaustively(),
            places(),
            at,
            check,
            body,
            later));
  }
}
