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

/**
 * What every {@code forAll(…)} chain says besides its examples: {@code .via}, {@code .tries} and
 * {@code .seed}. The typed parts, {@code .example} and {@code .check}, are on each arity's class.
 */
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

  /** Where {@code forAll(…)} was called, for the manifest's {@code at}. */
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

  /** Refuses, saying {@code why}, an example that isn't {@code width} values, before any try. */
  final void examplesOf(int width, String why) {
    if (examples.stream().anyMatch(example -> example.values().length != width)) {
      throw new IllegalStateException(why);
    }
  }

  /**
   * Where the example before this came from, {@code .via("issue 123")}: shown if it fails. The
   * {@code mutastic:} prefix is kept for counterexamples mutastic proposes.
   */
  public final S via(String text) {
    if (examples.isEmpty()) {
      throw new IllegalStateException(
          ".via(…) says where an example came from: put it after .example(…)");
    }
    var last = examples.remove(examples.size() - 1);
    examples.add(new Runner.Example(last.values(), text));
    return self();
  }

  /**
   * Random tries after the examples; unless said, 100, or for a stateful property 500 for each step
   * and at least 1,000 (decision 185). {@code PROPTASTIC_TRIES} wins.
   */
  public final S tries(int n) {
    if (n < 0) {
      throw new IllegalArgumentException("tries can't be negative: " + n);
    }
    tries = java.util.OptionalInt.of(n);
    return self();
  }

  /** The tries made when the chain doesn't say: {@value Settings#TRIES_BY_DEFAULT}. */
  int triesByDefault() {
    return Settings.TRIES_BY_DEFAULT;
  }

  /** The seed of the random tries, over {@code PROPTASTIC_SEED}: {@code .seed(0x5eed)}. */
  public final S seed(long n) {
    seed = OptionalLong.of(n);
    return self();
  }

  /**
   * Runs every value the draws can take, once each, in place of random tries, so a pass has checked
   * them all: {@code forAll(sides(), booleans()).exhaustively()}. Draws with more than 100,000
   * values, such as a list, a string or an unbounded number, are refused (decision 47).
   */
  public final S exhaustively() {
    exhaustively = true;
    return self();
  }

  /**
   * Runs each try under a drawn default locale and time zone, put back after: {@code Locale.ROOT},
   * tr-TR, de-DE, ar or th-TH-u-nu-thai, and a zone from the calendar's, UTC first, drawn after the
   * property's own draws, so a failure shrinks toward {@code Locale.ROOT} and UTC and names the
   * ones it needs. Code that formats, parses or upper-cases with the JVM's defaults then fails
   * here, not only on a machine set so. The defaults are the JVM's, so every {@code .ambient()}
   * property takes one lock, and code on other threads sees them while a try runs: run such tests
   * apart. A pinned example runs under {@code Locale.ROOT} and UTC (decision 162).
   */
  public final S ambient() {
    ambient = true;
    return self();
  }

  /**
   * The property's own name for its corpus, {@code .id("fields-round-trip")}: without one, the
   * corpus is keyed on the test's class and method, so renaming or moving the test starts it
   * afresh. With one, the corpus goes where the property goes. Letters, digits, {@code .}, {@code
   * _} and {@code -}.
   */
  public final S id(String name) {
    if (!name.matches("[A-Za-z0-9._-]+")) {
      throw new IllegalArgumentException(
          "an id is letters, digits, '.', '_' and '-', as a directory name is: " + name);
    }
    id = java.util.Optional.of(name);
    return self();
  }

  /**
   * An outcome of the model the property follows that these draws can't reach, and why: the run
   * doesn't ask for it, and the reason is printed. It fails if the outcome comes up after all.
   */
  public final S unreachable(String outcome, String reason) {
    unreachable.put(outcome, reason);
    return self();
  }

  /**
   * A health check that's fine for this property, and why: {@code .allow("filter", "most strings
   * aren't dates")}. The check isn't made. The checks are {@code filter}, {@code large} and {@code
   * slow} (decision 46).
   */
  public final S allow(String check, String reason) {
    Health.named(check);
    allowed.put(check, reason);
    return self();
  }

  /**
   * Runs the property against {@code model}: each try's values to the model, and to {@code answer},
   * the code's answer, which must be the one the model allows. Then the floor: every outcome the
   * model names came up, or is {@link #unreachable}. A Lean model that can't start skips it, where
   * that's on (decision 179): no tries, no event, and a line saying why.
   */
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

  /** {@link #follow(Model, Serializable, Answering)}, the model started. */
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
    Following.floor(running, counts, unreachable, pass.again());
    int passed =
        pass.counted(HowSure.Unit.TRIES)
            .with("model", Following.model(running))
            .with("outcomes", Following.outcomes(running, reached, unreachable))
            .write();
    System.out.println(Colour.painted(Following.claim(running, counts, unreachable, passed)));
  }

  /** The code's answer to a try's values, for {@link #follow}. */
  @FunctionalInterface
  interface Answering {
    @org.jspecify.annotations.Nullable
    Object answer(Object[] values) throws Throwable;
  }

  /**
   * Gives {@code other} this chain's tries, if it said any, its seed and id, as {@code .threads(n)}
   * does; examples stay, since they're of steps on one thread.
   */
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

  /** The outcomes said to be unreachable, and why. */
  final java.util.Map<String, String> unreachable() {
    return java.util.Collections.unmodifiableMap(unreachable);
  }

  /**
   * Whether a random pass over few values hints at {@link #exhaustively}: a plain property's draws,
   * not steps, whose runs it hasn't been shown to count.
   */
  boolean hintsExhaustively() {
    return true;
  }

  /** Runs the property; on a pass, writes its event and says how many random tries it passed. */
  final int run(Serializable check, Runner.Body body) {
    return passing(check, body).counted(HowSure.Unit.TRIES).write();
  }

  /** {@link #run(Serializable, Runner.Body)} over {@code drawn} in place of the chain's draws. */
  final void run(List<Domain<?>> drawn, Serializable check, Runner.Body body) {
    passing(drawn, check, body, null).counted(HowSure.Unit.TRIES).write();
  }

  /** Runs the property; on a pass, the pass, its event left for the caller to finish and write. */
  final Runner.Passed passing(Serializable check, Runner.Body body) {
    return passing(check, body, null);
  }

  /** {@link #passing(Serializable, Runner.Body)}, then {@code later}'s check of the tries. */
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
            at,
            check,
            body,
            later));
  }
}
