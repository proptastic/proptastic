package io.proptastic;

import io.proptastic.core.Bug;
import io.proptastic.core.Caller;
import io.proptastic.core.Choices;
import io.proptastic.core.Colour;
import io.proptastic.core.Corpus;
import io.proptastic.core.Events;
import io.proptastic.core.Host;
import io.proptastic.core.HowSure;
import io.proptastic.core.Manifest;
import io.proptastic.core.Names;
import io.proptastic.core.Plain;
import io.proptastic.core.Played;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Report;
import io.proptastic.core.Report.Fact;
import io.proptastic.core.Settings;
import io.proptastic.core.Show;
import io.proptastic.core.Shrinker;
import io.proptastic.core.Spans;
import io.proptastic.core.Statistics;
import io.proptastic.core.Store;
import io.proptastic.core.Token;
import io.proptastic.core.Traced;
import io.proptastic.core.TypedChoices;
import java.io.IOException;
import java.io.Serializable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/// Runs one property: its examples, then a saved counterexample, then its corpus entries, then
/// random inputs, `tries` in all (corpus entries count, except in the `pr` profile). On a failure
/// it shrinks the choice sequence and throws a [PropertyFailure]: the check's own message, then
/// proptastic's report of the smallest input and the line that pins it.
final class Runner {
  private Runner() {}

  /// The check, given the drawn values in order.
  @FunctionalInterface
  interface Body {
    void run(Object[] values) throws Throwable;
  }

  /// A check made once a property's tries all ran, not as each runs: TLC judging the steps the runs
  /// of a spec with no graph took. If a try failed it, the tries run again, in the order they ran,
  /// each judged as it runs, so the first that failed it fails, and shrinks, as if judged then.
  interface Later {
    /// Whether a try failed it; from then on, each try is judged as it runs.
    boolean failed();
  }

  /// A pinned example: its values, and where it came from if `.via` said.
  // Never compared or hashed, only carried from where it is made to where it is read: equality by
  // the arrays' identity, which the check warns of, is never asked.
  @SuppressWarnings("ArrayRecordComponent")
  record Example(Object[] values, @Nullable String via) {}

  /// What a chain said.
  record Spec(
      List<Domain<?>> draws,
      List<Example> examples,
      int tries,
      OptionalLong seed,
      Optional<String> id,
      Map<String, String> allowed,
      boolean exhaustively,
      boolean ambient,
      boolean hintsExhaustively,
      @Nullable Places<?> places,
      Optional<Caller.Place> at,
      Serializable check,
      Body body,
      @Nullable Later later) {}

  /// How one try went: `failure` is null unless it failed, and `by` says what discarded it, if
  /// something did.
  record Attempt(
      TypedChoices drawn,
      @Nullable String by,
      @Nullable Throwable failure,
      IdentityHashMap<Object, Supplier<String>> written) {
    Attempt(TypedChoices drawn, @Nullable String by, @Nullable Throwable failure) {
      this(drawn, by, failure, new IdentityHashMap<>());
    }

    boolean failed() {
      return failure != null;
    }

    boolean discarded() {
      return by != null;
    }
  }

  /// What a random try is marked with when a corpus entry already ran its input.
  static final String DUPLICATE = "a corpus entry";

  /// Mixed into the run's seed for the targeted tries' own stream, so the random tries keep theirs.
  private static final long TARGETING = 0x7A26E7ED5EEDL;

  private static final long STREAM = 0x12E7177L;

  /// `value`'s bits spread over all 64, so inputs a few apart give outputs nothing alike: the
  /// finaliser `SplittableRandom` draws each value through (Stafford's mix 13).
  static long mixed(long value) {
    long bits = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
    bits = (bits ^ (bits >>> 27)) * 0x94D049BB133111EBL;
    return bits ^ (bits >>> 31);
  }

  /// At most this many discarded tries per counted one before the property gives up.
  static final int DISCARDS_PER_TRY = 10;

  /// The labels `classify` marks in the try that's running, if one is.
  static final ThreadLocal<Map<String, Boolean>> LABELS = new ThreadLocal<>();

  /// Whether the try running on this thread has marked a label.
  static boolean marked() {
    var labels = LABELS.get();
    return labels != null && !labels.isEmpty();
  }

  /// What `of` gives, the labels it marks not this try's.
  static <T> T unmarked(Supplier<T> of) {
    var labels = LABELS.get();
    LABELS.remove();
    try {
      return of.get();
    } finally {
      LABELS.set(labels);
    }
  }

  /// The sizes the try that's running draws, if it's one the run counts (decision 100).
  static final ThreadLocal<List<Sizes.Drawn>> SIZES = new ThreadLocal<>();

  /// For the health checks, what the try that's running took to draw: the nanoseconds, then how
  /// many values filters drew and how many they rejected.
  static final ThreadLocal<long[]> DRAWING = new ThreadLocal<>();

  /// A value a filter drew in the try that's running, kept or rejected.
  static void filtered(boolean kept) {
    var drawing = DRAWING.get();
    if (drawing != null) {
      drawing[1]++;
      drawing[2] += kept ? 0 : 1;
    }
  }

  /// The scores `target` gives the try that's running, by label.
  static final ThreadLocal<Map<String, Double>> TARGETS = new ThreadLocal<>();

  /// The share of tries `require` asks of each label, kept across a run's tries.
  static final ThreadLocal<Map<String, Double>> REQUIRED = new ThreadLocal<>();

  /// Runs the property, and on a pass says how many random tries it passed: what a pass may claim
  /// about the inputs drawn, the examples and corpus entries left out. The pass's event is left for
  /// the caller to write, once it has added what it knows.
  static Passed check(Spec spec) {
    var caller = Caller.find();
    var command = Host.command(caller);
    var settings = Settings.fromSystem(spec.tries(), spec.seed(), command);
    var names = names(spec, Names.of(spec.check(), spec.draws().size()));
    var shape = String.join(",", spec.draws().stream().map(Domain::shape).toList());
    var key = Corpus.key(caller.running().getName(), caller.signature(), spec.id());
    return new Run(
            caller,
            command,
            settings,
            spec,
            names,
            System.nanoTime(),
            key,
            shape,
            Corpus.fingerprint(shape),
            new Ran())
        .go();
  }

  /// What draws a failing input again.
  private enum By {
    /// The run's seed: a run from it finds the input again.
    SEED,
    /// What this machine kept, or a search: no seed draws the input again.
    KEPT,
    /// The replay token the run was given.
    TOKEN
  }

  /// What a failing try left, for its report: how it was found, and the labels counted so far.
  private record Found(
      Attempt attempt,
      long seed,
      By by,
      String how,
      int tried,
      int discarded,
      Map<String, Integer> counts,
      Map<String, Sizes.Percentiles> sizes,
      boolean fromCorpus,
      @Nullable String savedUnder) {
    Found(
        Attempt attempt,
        long seed,
        By by,
        String how,
        int tried,
        int discarded,
        Map<String, Integer> counts,
        boolean fromCorpus) {
      this(attempt, seed, by, how, tried, discarded, counts, Map.of(), fromCorpus, null);
    }
  }

  /// What shrinking left: the smallest failing try, whether it's smaller than the one found,
  /// whether the input passed when run again (flaky), and the steps shrinking took.
  private record Shrunk(Attempt last, boolean shrunk, boolean flaky, int steps) {}

  /// The smallest input as a failure shows it, its values, the pin line, the rerun line and its
  /// replay token.
  // Never compared or hashed, as Attempt isn't.
  @SuppressWarnings("ArrayRecordComponent")
  private record Shown(
      Object[] values,
      Show show,
      String input,
      Optional<String> pin,
      Optional<String> rerun,
      Optional<String> token,
      List<String> anyOf,
      List<Explain.Said> said) {
    Shown(Object[] values, Show show, String input, Optional<String> pin) {
      this(values, show, input, pin, Optional.empty(), Optional.empty(), List.of(), List.of());
    }

    /// This, with how to run it again.
    Shown again(Optional<String> rerun, Optional<String> token) {
      return new Shown(values, show, input, pin, rerun, token, anyOf, said);
    }

    /// This, saying which draws fail whatever their value (decision 60), and each draw as `said`
    /// says it, its input written `input` (decisions 192 and 193).
    Shown explained(List<String> drawsThatDidntMatter, List<Explain.Said> said, String input) {
      return new Shown(
          values,
          show,
          input,
          pin,
          rerun,
          token,
          List.copyOf(drawsThatDidntMatter),
          List.copyOf(said));
    }
  }

  /// The fact naming the tz database a region zone's rules came from (decision 91).
  static final String TZDB = "tzdb";

  /// The warning when a counterexample saved under one tz database fails again under another: a
  /// zone's rules, and so the value its choices draw, may differ.
  static String otherTzdb(String saved) {
    return Plain.format(
        ("saved under tzdb %s, replayed under %s: a zone's rules may have changed, and with"
            + " them the value its choices draw"),
        saved,
        ZoneDomain.tzdb());
  }

  /// [#otherTzdb], for an input a replay token gave.
  static String otherTzdbOfToken(String made) {
    return Plain.format(
        ("the token was made under tzdb %s and replayed under %s: a zone's rules may have changed,"
            + " and with them the value its choices draw"),
        made,
        ZoneDomain.tzdb());
  }

  /// The fact naming the draws that fail whatever their value (decision 60).
  static final String FAILS_FOR_ANY = "fails for any";

  /// What follows a draw's place in the `!` line for a draw with no name (decision 187).
  static final String NO_NAME = " has no name: name its domain with .named(\"…\")";

  /// How a saved counterexample's failure is said, in the header.
  private static final String SAVED = "failed on its saved counterexample";

  /// How a replay token's failure is said, in the header.
  private static final String REPLAYED = "failed on the replayed input";

  /// What discards a try once its values are drawn, before its check runs; null for nothing.
  @FunctionalInterface
  private interface Unready {
    @Nullable String by(Choices drawn);
  }

  /// A replay token's choices aren't what the property draws, told before its check runs.
  private static final class Misfit extends RuntimeException {
    private static final long serialVersionUID = 1L;

    Misfit() {
      super("the token doesn't fit", null, false, false);
    }
  }

  private static final String FLAKY =
      "flaky: the same input passed and failed, so the result depends on more than the input:\n"
          + "time, shared state, threads or iteration order. A pinned example will be flaky too.";

  /// The note under a pin that names its steps by name: where a pin the compiler checks comes from.
  static final String TYPED_PINS = "typed pins come from @StepBuilder";

  /// What ran, in order, for a [Later] check to run again: the saved counterexample, if it passed,
  /// then each try.
  private static final class Ran {
    Optional<Store.Saved> saved = Optional.empty();
    final List<TypedChoices> tries = new ArrayList<>();

    /// The tries that passed, for `nondeterministic` to run some again (decision 160).
    final Determinism determinism = new Determinism();
  }

  /// Each draw's name: its `.named` label, else the name javac kept for the check's parameter, else
  /// none (decision 141).
  private static List<@Nullable String> names(Spec spec, Optional<List<String>> read) {
    var names = new ArrayList<@Nullable String>();
    for (int i = 0; i < spec.draws().size(); i++) {
      var label = Named.labelOf(spec.draws().get(i));
      names.add(label != null ? label : read.isPresent() ? read.get().get(i) : null);
    }
    return names;
  }

  /// The property's tries as the explain phase runs them (decisions 192 and 193): a try fails as
  /// the shrunk input did when it fails as `bug`.
  private record Redraws(Run run, Bug bug, int redraws) implements Trial {
    @Override
    public Object @Nullable [] draw(Choices choices) {
      try {
        return run.draw(choices);
      } catch (Source.Rejected | Choices.Overrun rejected) {
        return null;
      }
    }

    @Override
    public Trial.Went run(Choices choices) {
      var attempt = run.attempt(choices);
      var tried =
          attempt.discarded()
              ? Tried.REJECTED
              : run.sameBug(attempt, bug) ? Tried.FAILED : Tried.PASSED;
      return new Trial.Went(tried, attempt.drawn());
    }

    @Override
    public Show show() {
      return run.show();
    }
  }

  private record Run(
      Caller caller,
      Optional<String> command,
      Settings settings,
      Spec spec,
      List<@Nullable String> names,
      long started,
      String key,
      String shape,
      String fingerprint,
      Ran ran) {

    /// Every value the draws can take, for `.exhaustively()`; refused if there are too many.
    private List<TypedChoices> every() {
      return Exhaustive.every(this::draw, Exhaustive.MOST)
          .orElseThrow(() ->
              new IllegalArgumentException(
                  Plain.format(
                      ("%s: .exhaustively() runs every value, but its draws have more than %,d:"
                          + " bound them, or draw them at random"),
                      caller.shown(),
                      Exhaustive.MOST)));
    }

    /// The rerun line for `seed`, where the host's command is known and no chain set one.
    Optional<String> rerun(long seed) {
      return spec.seed().isPresent()
          ? Optional.empty()
          : command.map(known -> Host.rerun(known, Settings.hex(seed)));
    }

    /// The property's event, as it starts: named as events name it, `ShowcaseTest#sortKeepsSize`,
    /// and by the name its framework shows, when the code gives one.
    Map<String, Object> event(String reason) {
      return Events.event(reason, caller.property(), caller.display(), began());
    }

    /// When the property started, as its events say.
    Instant began() {
      return Instant.now().minusNanos(System.nanoTime() - started);
    }

    /// Every try; on a pass, the random tries it passed, and its event.
    Passed go() {
      // taken first: a plan armed for this property ends with it, whatever ends it
      var plan = Fuzzing.take(caller.id());
      if (plan.isEmpty() && settings.token().isPresent()) {
        return replayed(settings.token().get());
      }
      // first, so a property that fails on an example or a saved counterexample is re-keyed too
      rekey(settings.corpus().map(root -> Corpus.of(root, key)));
      examples();
      // the manifest line once the examples pass, before any replay or try, so a property whose
      // saved counterexample fails again has its line too (decision 29)
      long seed = seeded();
      var store = new Store(settings.dir());
      if (settings.replay()) {
        replayCounterexample(store);
      }
      var corpus = settings.corpus().map(root -> Corpus.of(root, key));
      corpus.ifPresent(found -> found.describe(key, fingerprint, shape));
      var entries = corpus.map(Corpus::entries).orElse(List.of());
      matrix(entries);
      if (plan.isPresent()) {
        return searched(plan.get(), store, corpus, entries);
      }
      var tries = tries(entries, stream(seed), seed);
      tries.start(store, corpus, seed);
      var incomplete = covered(tries, store, corpus, seed);
      after(tries, store, corpus, seed);
      return passed(tries, seed, incomplete);
    }

    /// The run's seed, the one set or a new one, and its line in the manifest.
    private long seeded() {
      long seed = settings.seed().orElseGet(() -> new SecureRandom().nextLong() & Long.MAX_VALUE);
      Manifest.record(settings.dir(), manifested(seed));
      return seed;
    }

    /// The one input `token` holds, and nothing else (decision 226): it fails the property as any
    /// counterexample does, but isn't shrunk, or the property passes on it. A token this property
    /// didn't draw is refused, whatever the check made of it.
    private Passed replayed(Token token) {
      long seed = seeded();
      var attempt = replay(token);
      var later = spec.later();
      if (later != null && later.failed()) {
        attempt = replay(token); // judged as it runs, this time
      }
      if (attempt.failed()) {
        var found =
            new Found(
                attempt, seed, By.TOKEN, REPLAYED, 0, 0, Map.of(), Map.of(), false, token.tzdb());
        fail(
            new Store(settings.dir()),
            Optional.empty(),
            found,
            new Shrunk(attempt, false, false, 0));
      }
      System.out.println(Colour.painted(replayedPass(token, attempt)));
      Events.write(settings.dir(), caller.id(), replayedEvent(token, attempt, seed));
      return Passed.replayed(this);
    }

    /// The try `token` replays; refused if its choices aren't what this property draws.
    private Attempt replay(Token token) {
      Attempt attempt;
      try {
        attempt =
            attemptUnless(drawn -> fitting(token, drawn.drawn()), Choices.replay(token.choices()));
      } catch (Misfit misfit) {
        throw refused(token);
      }
      if (!token.fits(caller.id(), attempt.drawn())) {
        throw refused(token);
      }
      return attempt;
    }

    /// Refuses `drawn`, what the draws made before the check runs, unless it can be `token`'s: all
    /// of it, or, of steps, which may draw as they're taken, its start. It discards none.
    private @Nullable String fitting(Token token, TypedChoices drawn) {
      boolean fits =
          (!spec.hintsExhaustively() && drawn.size() < token.size())
              ? token.startsAs(drawn)
              : drawn.size() == token.size() && token.fits(caller.id(), drawn);
      if (!fits) {
        throw new Misfit();
      }
      return null;
    }

    private IllegalArgumentException refused(Token token) {
      return new IllegalArgumentException(
          Plain.format(
              "proptastic: the replay token %s doesn't fit %s: it's from another test, or this"
                  + " one's domains have changed since",
              token.shown(), caller.shown()));
    }

    /// What a replay that didn't fail says: that it passed, or what discarded the input; and that
    /// another tz database may have drawn another.
    private String replayedPass(Token token, Attempt attempt) {
      var said =
          attempt.discarded()
              ? Plain.format("%s discarded the replayed input: %s", caller.shown(), attempt.by())
              : Plain.format("%s passed on the replayed input", caller.shown());
      var made = token.tzdb();
      return made == null || made.equals(ZoneDomain.tzdb())
          ? said
          : Report.block(said, List.of(), List.of(otherTzdbOfToken(made)), Report.width());
    }

    /// The event of a replay that didn't fail: a pass of one try, none drawn from its seed.
    private Map<String, Object> replayedEvent(Token token, Attempt attempt, long seed) {
      var event = event("property-passed");
      event.put("tries", attempt.discarded() ? 0 : 1);
      event.put("discarded", attempt.discarded() ? 1 : 0);
      event.put("seed", Settings.hex(seed));
      event.put("corpus", 0);
      event.put("profile", settings.profile().name().toLowerCase(Locale.ROOT));
      event.put("statistics", Map.of());
      event.put("token", token.text());
      event.put("durationMs", (System.nanoTime() - started) / 1_000_000);
      return event;
    }

    /// The tries to make: the corpus's entries, then every state, every value or random draws.
    private Tries tries(List<Corpus.Entry> entries, SplittableRandom random, long seed) {
      var every = spec.exhaustively() && spec.places() == null ? every() : null;
      var tries = new Tries(this, entries, random, every);
      tries.targeting = new Targeting(new SplittableRandom(seed ^ TARGETING));
      return tries;
    }

    /// Once the tries pass: the [Later] check, then `nondeterministic`'s second runs.
    private void after(Tries tries, Store store, Optional<Corpus> corpus, long seed) {
      later(tries, store, corpus, seed);
      ran.determinism.afterTries(again(seed, tries.ranOut));
    }

    /// How `nondeterministic` runs this property's choices again, and what it says when they give
    /// another outcome (decision 160).
    private Determinism.Again again(long seed, boolean ranOut) {
      return new Determinism.Again(
          caller.shown(),
          spec.allowed().containsKey(Determinism.CHECK),
          drawn -> attempt(Choices.replay(drawn)),
          (one, other) -> Bug.of(one, caller.type()).same(Bug.of(other, caller.type())),
          ranOut,
          seed,
          rerun(seed));
    }

    /// The [Later] check, once the tries ran: if a try failed it, the examples, the saved
    /// counterexample and the tries run again, in order, judged as they run, and the first to fail
    /// fails the property. The saved counterexample goes only once it's been judged.
    private void later(Tries tries, Store store, Optional<Corpus> corpus, long seed) {
      var later = spec.later();
      if (later != null && later.failed()) {
        examples();
        ran.saved.ifPresent(saved -> replaySaved(store, saved));
        tries.again(store, corpus, seed);
      }
      ran.saved.ifPresent(saved -> store.delete(caller.id()));
    }

    /// The run's random stream for `seed`, keyed on the test's signature: the seed and the
    /// signature mixed, so seeds a few apart draw unrelated streams, not one stream a few draws on.
    private SplittableRandom stream(long seed) {
      return new SplittableRandom(mixed(mixed(seed ^ STREAM) + caller.signature().hashCode()));
    }

    /// A coverage-guided search in place of the random tries (decision 69), for fuzz's worker: a
    /// failure shrinks and is saved as any other; else no pass, and no pass's event, as fuzz never
    /// claims one.
    private Passed searched(
        Fuzzing.Plan plan, Store store, Optional<Corpus> corpus, List<Corpus.Entry> entries) {
      var seeds = new ArrayList<TypedChoices>(plan.from());
      entries.forEach(entry -> seeds.add(entry.choices()));
      var fuzz = new Fuzz(this::attempt, plan);
      var outcome = fuzz.search(seeds);
      var failed = outcome.failed();
      Fuzzing.ended(
          new Fuzzing.Result(outcome.progress(), false, null, fuzz.kept(), fuzz.reached()));
      if (failed != null) {
        long tried = outcome.progress().tries();
        var how = Plain.format("failed after %,d tries of a search", tried);
        boolean known = plan.known(entries, tried, failed.drawn());
        var found = new Found(failed, plan.seed(), By.KEPT, how, (int) tried, 0, Map.of(), known);
        try {
          fail(store, corpus, found);
        } finally {
          // the id the store made, read back from it: the worker names the counterexample by it
          var saved = store.load(caller.id()).map(Store.Saved::id).orElse(null);
          Fuzzing.ended(
              new Fuzzing.Result(outcome.progress(), true, saved, fuzz.kept(), fuzz.reached()));
        }
      }
      return new Passed(0, null, this, null, new Counted(0, 0));
    }

    /// The property's line in the run's manifest, its fields in [Manifest#FIELDS]' order.
    private Map<String, Object> manifested(long seed) {
      var line = new LinkedHashMap<String, Object>();
      line.put("id", caller.id());
      line.put("class", caller.running().getName());
      line.put("method", caller.name());
      line.put("signature", caller.signature());
      line.put("key", key);
      line.put("domains", shape);
      line.put("seed", Settings.hex(seed));
      line.put(
          "seeded",
          spec.seed().isPresent() ? "chain" : settings.seed().isPresent() ? "setting" : "random");
      line.put("tries", settings.tries());
      line.put("budget", settings.budget().map(Settings::said).orElse(null));
      line.put("profile", settings.profile().name().toLowerCase(Locale.ROOT));
      line.put("at", spec.at().map(Run::place).orElse(null));
      line.put("task", Host.task().orElse(null));
      line.put("displayName", caller.display().orElse(null));
      return line;
    }

    /// A place in the source as the manifest and the events write it: its path and line.
    private static Map<String, Object> place(Caller.Place place) {
      var out = new LinkedHashMap<String, Object>();
      out.put("path", place.path());
      out.put("line", place.line());
      return out;
    }

    /// The counterexample saved by the last run, first: it fails again, or it goes.
    private void replayCounterexample(Store store) {
      var saved = store.load(caller.id());
      if (saved.isEmpty()) {
        return;
      }
      replaySaved(store, saved.get());
      if (spec.later() == null) {
        store.delete(caller.id());
      } else {
        ran.saved = saved; // deleted once the later check has judged it
      }
    }

    /// The saved counterexample, run: it fails the property if it fails.
    private void replaySaved(Store store, Store.Saved saved) {
      var attempt = attempt(Choices.replay(saved.choices()));
      if (attempt.failed()) {
        var how = SAVED;
        fail(
            store,
            Optional.empty(),
            new Found(
                attempt,
                saved.seed(),
                By.KEPT,
                how,
                0,
                0,
                new LinkedHashMap<>(),
                Map.of(),
                false,
                saved.tzdb()));
      }
    }

    /// Whether each label `require` asked for came up often enough: more tries while that's unsure,
    /// a failure once a label is surely too rare, and the labels still unsure at the cap,
    /// incomplete, which fail the property when `PROPTASTIC_INCOMPLETE=fail` (decisions 45 and
    /// 107).
    private List<Coverage.Unsure> covered(
        Tries tries, Store store, Optional<Corpus> corpus, long seed) {
      if (tries.required.isEmpty()) {
        return List.of();
      }
      double certainty = Settings.certainty();
      var judge = new Coverage.Judge(tries.required, certainty, tries.exact());
      int most = tries.limit * Coverage.MORE;
      var verdict = judge.look(tries.counts, tries.tried - 1);
      while (!verdict.unsure().isEmpty()
          && verdict.tooRare().isEmpty()
          && tries.limit < most
          && settings.tries() > 0
          && !tries.ranOut) {
        tries.limit = Math.min(most, tries.limit * 2);
        tries.run(store, corpus, seed);
        verdict = judge.look(tries.counts, tries.tried - 1);
      }
      if (!verdict.tooRare().isEmpty()) {
        throw tooRare(tries, verdict.tooRare(), seed);
      }
      if (!verdict.unsure().isEmpty()) {
        incomplete(tries, verdict.unsure(), certainty, seed);
      }
      return verdict.unsure();
    }

    /// Labels still unsure at the cap: printed under a pass, or, with `PROPTASTIC_INCOMPLETE=fail`,
    /// the property's failure with the `classify` table.
    private void incomplete(
        Tries tries, List<Coverage.Unsure> labels, double certainty, long seed) {
      boolean fails = Settings.incompleteFails();
      int ran = tries.tried - 1;
      var facts = new ArrayList<>(Coverage.incomplete(labels, certainty));
      command.ifPresent(
          known -> facts.add(new Fact(Report.RERUN, Host.rerun(known, Settings.hex(seed)))));
      var header =
          Plain.format(
              "%s %s incomplete after %,d tries (seed %s)",
              caller.shown(),
              fails ? "failed: its coverage is" : "passed, but its coverage is",
              ran,
              Settings.hex(seed));
      var warnings = fails ? List.of(Coverage.SETTLE) : List.of(Coverage.SETTLE, Coverage.TO_FAIL);
      var block = Report.block(header, facts, warnings, Report.width());
      if (fails) {
        var message =
            block + "\n\n" + Statistics.table(tries.counts, ran) + sizesTable(tries.sizes());
        var names = labels.stream().map(Coverage.Unsure::label).toList();
        tries.inconclusive(new Ended(Inconclusive.COVERAGE, names, message), seed);
        throw new AssertionError(message);
      }
      System.out.println(Colour.painted(block));
    }

    /// The failure for labels surely too rare: a fact for each, the rerun line, then the table.
    private AssertionError tooRare(Tries tries, List<String> labels, long seed) {
      int ran = tries.tried - 1;
      var facts = new ArrayList<Fact>();
      for (var label : labels) {
        int held = tries.counts.getOrDefault(label, 0);
        double asked = tries.required.getOrDefault(label, 0.0);
        facts.add(new Fact("too rare", Coverage.told(label, held, ran, asked)));
      }
      command.ifPresent(
          known -> facts.add(new Fact(Report.RERUN, Host.rerun(known, Settings.hex(seed)))));
      var header =
          Plain.format(
              "%s covered too little in %,d tries (seed %s)",
              caller.shown(), ran, Settings.hex(seed));
      var message =
          Report.block(header, facts, List.of(Coverage.HINT), Report.width())
              + "\n\n"
              + Statistics.table(tries.counts, Math.max(1, ran))
              + sizesTable(tries.sizes());
      tries.inconclusive(new Ended(Inconclusive.COVERAGE, labels, message), seed);
      return new AssertionError(message);
    }

    /// A random pass over draws with no more values than it tried, nor than `.exhaustively()` runs:
    /// how to check them all.
    private void hintExhaustively(int ran) {
      Exhaustive.every(this::draw, Math.min(ran, Exhaustive.MOST))
          .ifPresent(every ->
              System.out.println(
                  Colour.painted(Exhaustive.hint(caller.shown(), ran, every.size()))));
    }

    /// Says a pass visited every state or ran every value, or, of a random one, that it could have.
    private void sayWhatRan(Tries tries, int ran) {
      if (tries.states != null) {
        System.out.println(Colour.painted(tries.states.passed(caller.shown())));
      } else if (tries.every != null) {
        System.out.println(Colour.painted(Exhaustive.passed(caller.shown(), ran, tries.discarded)));
      } else if (spec.hintsExhaustively()) {
        hintExhaustively(ran);
      }
    }

    /// What a pass its budget cut short says: how far it came.
    private String ranOut(Tries tries, int ran) {
      var budget = Settings.said(settings.budget().orElseThrow());
      return tries.states != null
          ? tries.states.ranOut(caller.shown(), budget)
          : Plain.format(
              "proptastic: %s passed %,d of %,d tries before its budget of %s ran out%n",
              caller.shown(), ran, tries.limit, budget);
    }

    private Passed passed(Tries tries, long seed, List<Coverage.Unsure> incomplete) {
      int ran = tries.tried - 1;
      if (tries.ranOut) {
        System.err.print(ranOut(tries, ran));
      } else {
        sayWhatRan(tries, ran);
      }
      log(tries.ranOut ? "budget" : "passed", ran, "-", tries);
      printStatistics(tries, ran);
      var event = passedEvent(tries, seed, ran);
      if (!incomplete.isEmpty()) {
        event.put("incomplete", Coverage.recorded(incomplete, Settings.certainty()));
      }
      return new Passed(tries.drawn(), event, this, seed, tries.counted());
    }

    /// A pass's statistics, when asked for and there are any: the header, the classify table and
    /// the sizes table.
    private void printStatistics(Tries tries, int ran) {
      if ((tries.counts.isEmpty() && tries.sizes.isEmpty()) || !Statistics.onRequest()) {
        return;
      }
      System.out.println(Statistics.passed(caller.shown(), ran, tries.discarded));
      if (!tries.counts.isEmpty()) {
        System.out.println(Statistics.table(tries.counts, Math.max(1, ran)));
      }
      if (!tries.sizes.isEmpty()) {
        System.out.println(Statistics.sizes(rows(tries.sizes())));
      }
    }

    /// Writes the event of a property that failed though no input broke its check, so it has no
    /// counterexample (decision 218).
    private void inconclusive(Ended ended, long seed, Counted counted) {
      var event = event("property-inconclusive");
      event.put("why", ended.why().json);
      event.put("names", ended.names());
      event.put("tries", counted.tries());
      event.put("discarded", counted.discarded());
      event.put("seed", Settings.hex(seed));
      event.put("rerun", rerun(seed).orElse(null));
      event.put("durationMs", (System.nanoTime() - started) / 1_000_000);
      event.put("rendered", ended.message());
      Events.write(settings.dir(), caller.id(), event);
    }

    private Map<String, Object> passedEvent(Tries tries, long seed, int ran) {
      var event = event("property-passed");
      event.put("tries", ran);
      event.put("discarded", tries.discarded);
      event.put("seed", Settings.hex(seed));
      event.put("corpus", tries.fromCorpus);
      event.put("profile", settings.profile().name().toLowerCase(Locale.ROOT));
      if (tries.ranOut) {
        event.put("budget", Settings.said(settings.budget().orElseThrow()));
      }
      event.put("statistics", tries.counts);
      putSizes(event, tries.sizes());
      if (tries.targeting.started()) {
        event.put("targets", tries.targeting.scores());
      }
      event.put("durationMs", (System.nanoTime() - started) / 1_000_000);
      return event;
    }

    /// One line for a measuring run, if `PROPTASTIC_LOG` names a file: the test's class (a mutant's
    /// renamed copy names its run), signature, whether counterexamples are recorded (as on a
    /// mutant's run), outcome, tries, corpus entries replayed, whether a counterexample came from
    /// the corpus (`corpus:<entry>`) or a random try, microseconds, then the corpus key, how many
    /// entries it had and how many of them were stale.
    private void log(String outcome, int tries, String by, Tries state) {
      settings
          .log()
          .ifPresent(file ->
              append(
                  file,
                  String.join(
                          "\t",
                          caller.running().getName(),
                          caller.signature(),
                          settings.record() ? "recording" : "-",
                          outcome,
                          Integer.toString(tries),
                          Integer.toString(state.fromCorpus),
                          by,
                          Long.toString((System.nanoTime() - started) / 1_000),
                          key,
                          Integer.toString(state.entries.size()),
                          Integer.toString(state.stale))
                      + "\n"));
    }

    /// With `PROPTASTIC_CORPUS_REKEY` on, each stale entry whose choices still decode under the
    /// domains as they are now is written again under them. Decoding the same is drawing each of
    /// its choices in order, each under the bound it was found with, none left over, and no filter
    /// rejecting it: the same input still.
    private void rekey(Optional<Corpus> corpus) {
      if (corpus.isEmpty() || !Settings.rekey()) {
        return;
      }
      for (var entry : corpus.get().entries()) {
        if (entry.staleUnder(fingerprint) && decodes(entry.choices())) {
          corpus.get().rekey(entry, fingerprint);
        }
      }
    }

    /// Whether `typed` draws as it was found: its choices, their bounds, and no more.
    private boolean decodes(TypedChoices typed) {
      var choices = Choices.replay(typed);
      try {
        draw(choices);
      } catch (RuntimeException e) {
        return false;
      }
      return choices.drawn().equals(typed);
    }

    /// On a mutant's run that asks for it (`PROPTASTIC_CORPUS_MATRIX` names a file, and
    /// `PROPTASTIC_MUTANT` the mutant), every entry is tried against the mutant, not only up to the
    /// first that fails, and each one's outcome appended to the file: the key, the entry, the
    /// mutant, `caught`, `passed` or `discarded`, and `stale` or `fresh`. That is the
    /// entry-by-mutant kill matrix a pruning pass keeps a minimal cover of. The run then goes on as
    /// usual.
    private void matrix(List<Corpus.Entry> entries) {
      var file = Settings.matrix();
      var mutant = Settings.mutant();
      if (file.isEmpty() || mutant.isEmpty() || entries.isEmpty()) {
        return;
      }
      var lines = new StringBuilder();
      for (var entry : entries) {
        lines
            .append(
                String.join(
                    "\t",
                    key,
                    entry.hash(),
                    mutant.get(),
                    outcome(entry),
                    entry.staleUnder(fingerprint) ? "stale" : "fresh"))
            .append('\n');
      }
      append(file.get(), lines);
    }

    /// How the mutant fared against one entry: `caught`, `discarded` or `passed`.
    private String outcome(Corpus.Entry entry) {
      Attempt attempt;
      LABELS.set(new LinkedHashMap<>());
      try {
        attempt = attempt(Choices.replay(entry.choices()));
      } finally {
        LABELS.remove();
      }
      return attempt.failed() ? "caught" : attempt.discarded() ? "discarded" : "passed";
    }

    /// The error for a property whose assumptions or filters rejected nearly every try.
    private String gaveUp(Map.Entry<String, Integer> by, int discarded, int checked) {
      int total = discarded + checked;
      return Plain.format(
          ("proptastic: %s gave up after %,d tries: %s rejected %d%% of them (%,d), so only %,d %s checked.\n"
              + "Build values that meet it, in place of discarding the rest: combine domains so every"
              + " value qualifies, as in\n"
              + "  forAll(domain(integers(), integers(), (a, b) -> new Pair(Math.min(a, b), Math.max(a, b))))"),
          caller.shown(),
          total,
          by.getKey(),
          Math.round(100.0 * by.getValue() / total),
          by.getValue(),
          checked,
          checked == 1 ? "was" : "were");
    }

    private void examples() {
      var examples = spec.examples();
      for (int i = 0; i < examples.size(); i++) {
        var example = examples.get(i);
        var failure = failure(example);
        if (failure != null) {
          throw failedExample(i + 1, examples.size(), example, failure);
        }
      }
    }

    /// What a pinned example threw, unless it was an assumption or nothing.
    private @Nullable Throwable failure(Example example) {
      try {
        body(Ambient.PLAIN, example.values().clone());
        return null;
      } catch (Source.Rejected e) {
        // an example the property isn't about: skipped
        return null;
      } catch (Throwable thrown) {
        return aborted(thrown) ? null : thrown;
      }
    }

    private PropertyFailure failedExample(
        int number, int examples, Example example, Throwable failure) {
      var traced = failure instanceof Traced;
      var input = traced ? ((Traced) failure).trace().steps(show()) : input(example.values());
      var via = example.via() == null ? "" : Plain.format(" (via %s)", Show.quoted(example.via()));
      var header =
          Plain.format("%s failed on example %,d of %,d%s", caller.shown(), number, examples, via);
      var fact = fact(key(traced, false), input, example.values());
      var report = Report.block(header, List.of(fact), List.of(), Report.width());
      var event = event("property-failed");
      event.put("example", number);
      event.put("shrunk", false);
      event.put("flaky", false);
      event.put("counterexample", counterexample(input, example.values()));
      event.put("assertion", failure.getMessage());
      event.put("rendered", report);
      Events.write(settings.dir(), caller.id(), event);
      return PropertyFailure.of(
          failure,
          report,
          "a pinned example failed",
          new PropertyFailure.Counterexample(input, null));
    }

    private void fail(Store store, Optional<Corpus> corpus, Found found) {
      // shrinking keeps to its own budget of runs, not the run's time: a try that failed ran in
      // time
      fail(store, corpus, found, shrink(found.attempt(), again(found.seed(), false)));
    }

    /// Fails the property on `outcome`, what shrinking left of `found`.
    private void fail(Store store, Optional<Corpus> corpus, Found found, Shrunk outcome) {
      var last = outcome.last();
      var tzdb = drewRegionZones(last.drawn()) ? ZoneDomain.tzdb() : null;
      if (settings.replay()) {
        store.save(caller.id(), found.seed(), last.drawn(), tzdb);
      }
      var again =
          shown(corpus, last)
              .again(
                  found.by() == By.TOKEN ? Optional.empty() : rerun(found.seed()),
                  Token.of(caller.id(), last.drawn(), tzdb).map(Token::text));
      var shown = explained(again, outcome, found.seed());
      var report = report(found, outcome, shown, tzdb);
      Events.write(settings.dir(), caller.id(), failedEvent(found, outcome, shown, report));
      throw PropertyFailure.of(
          Objects.requireNonNull(last.failure()),
          report,
          verdict(found),
          new PropertyFailure.Counterexample(shown.input(), shown.pin().orElse(null)));
    }

    /// The failure in a line, as it heads what an agent reads.
    private static String verdict(Found found) {
      return found.by() == By.TOKEN
          ? "a property failed on the replayed input"
          : Plain.format(
              "a property failed after %,d %s · seed %s",
              found.tried(), found.tried() == 1 ? "try" : "tries", Settings.hex(found.seed()));
    }

    /// `shown`, with the draws that fail whatever their value, once shrinking has left the input as
    /// small as it goes, the parts of each that didn't matter left out and each said by an earlier
    /// one it follows (decisions 60, 192 and 193); none for steps, which name their own.
    private Shown explained(Shown shown, Shrunk outcome, long seed) {
      var failure = outcome.last().failure();
      if (!outcome.shrunk() || failure == null || failure instanceof Traced) {
        return shown;
      }
      int redraws = Settings.redraws();
      var shrunk = outcome.last().drawn();
      var free =
          Explain.free(
              new Explain.Property(spec.draws(), spec.body(), redraws),
              shrunk,
              failure.getClass(),
              seed);
      var trial = new Redraws(this, Bug.of(failure, caller.type()), redraws);
      var draws = new Relations.Draws(shrunk, shown.values(), names);
      var said = Explain.general(trial, draws, free, seed);
      return shown.explained(
          free.stream().map(this::drawName).toList(), said, input(shown.values(), said));
    }

    /// A draw's name, or which of how many when it has none: `value 2 of 3` (decision 187).
    private String drawName(int place) {
      var name = names.get(place);
      if (name != null) {
        return name;
      }
      int draws = spec.draws().size();
      return draws == 1 ? "the value" : Plain.format("value %d of %d", place + 1, draws);
    }

    /// The `!` line saying how to name a draw with no name, which the counterexample shows bare:
    /// the first `fails for any` names, the one the reader is looking at, else the first (decision
    /// 189); none for one draw, nothing to tell it from, nor when every draw has a name (decision
    /// 187).
    private Optional<String> unnamed(List<String> failsForAny) {
      int first = names.indexOf(null);
      if (spec.draws().size() < 2 || first < 0) {
        return Optional.empty();
      }
      for (int place = first; place < names.size(); place++) {
        if (names.get(place) == null && failsForAny.contains(drawName(place))) {
          return Optional.of(drawName(place) + NO_NAME);
        }
      }
      return Optional.of(drawName(first) + NO_NAME);
    }

    /// The smallest input as the report shows it, added to the corpus if counterexamples are
    /// recorded.
    private Shown shown(Optional<Corpus> corpus, Attempt last) {
      // drawn again, as the check may have changed the values it was given
      var source = new Source(Choices.replay(last.drawn()));
      var values = draw(source);
      // the values a domain said how to write, as drawn this time (decision 95)
      var show = show().writing(source.written());
      var input = input(values);
      if (settings.record() && corpus.isPresent()) {
        // as found: unshrunk on a mutant's run, where shrinking is off
        corpus.get().add(last.drawn(), input, fingerprint);
      }
      if (last.failure() instanceof Traced traced) {
        // the steps as the failing try took them, not as drawn again here
        var steps = traced.trace();
        var stepsShow = show().writing(last.written());
        return new Shown(
            values, stepsShow, steps.steps(stepsShow), steps.pin(stepsShow, Integer.MAX_VALUE));
      }
      return new Shown(values, show, input, show.example(values, drawNames(), Integer.MAX_VALUE));
    }

    /// The smallest failing try shrinking finds from `found`, unless it's flaky or off.
    private Shrunk shrink(Attempt found, Determinism.Again checked) {
      // Replayed keeping each draw's span, which a random try doesn't, for the shrinker
      var again = attempt(Choices.spanned(found.drawn()));
      if (!again.failed()) {
        // it failed, then passed on the same input: shrinking would chase noise
        return new Shrunk(found, false, true, 0);
      }
      if (!settings.shrink()) {
        return new Shrunk(found, false, false, 0);
      }
      var bug = Bug.of(Objects.requireNonNull(found.failure()), caller.type());
      var traced = new AtomicReference<@Nullable Throwable>(found.failure());
      var result =
          Shrinker.shrinkRelated(
              sameBug(again, bug) ? again.drawn() : found.drawn(),
              Shrinker.Test.replaying(candidate -> stillFails(candidate, bug, traced, checked)),
              settings.shrinkBudget());
      var smallest = attempt(Choices.replay(result.choices()));
      return sameBug(smallest, bug)
          ? new Shrunk(withTrace(smallest, traced.get()), true, false, result.steps())
          : new Shrunk(found, false, false, 0);
    }

    /// What the replay `candidate` drew, if it fails as `bug`, its failure kept in `traced` when it
    /// has a message or a stack.
    private Shrinker.Ran stillFails(
        Choices candidate,
        Bug bug,
        AtomicReference<@Nullable Throwable> traced,
        Determinism.Again checked) {
      var attempt = attempt(candidate);
      ran.determinism.candidate(attempt.drawn(), attempt, checked);
      if (!sameBug(attempt, bug)) {
        return new Shrinker.Ran(attempt.drawn(), false);
      }
      var failure = attempt.failure();
      if (failure != null && !traceless(failure)) {
        traced.set(failure);
      }
      return new Shrinker.Ran(attempt.drawn(), true);
    }

    /// `smallest`, failing as `traced` did when the JIT threw its failure without a message or a
    /// stack ([Bug]): the latest failure of the same bug that had them, so the report still says
    /// what failed and where.
    private static Attempt withTrace(Attempt smallest, @Nullable Throwable traced) {
      var failure = smallest.failure();
      if (failure == null || traced == null || !traceless(failure)) {
        return smallest;
      }
      return new Attempt(smallest.drawn(), smallest.by(), traced, smallest.written());
    }

    /// Whether `failure` came with neither a message nor a stack, as a JIT's fast throw.
    private static boolean traceless(Throwable failure) {
      // the stack first: a spec's failure says what the spec allowed only once its message is read
      return failure.getStackTrace().length == 0 && failure.getMessage() == null;
    }

    /// Whether `attempt` failed as `bug`: a smaller input failing otherwise isn't it.
    private boolean sameBug(Attempt attempt, Bug bug) {
      var failure = attempt.failure();
      return failure != null && Bug.of(failure, caller.type()).same(bug);
    }

    /// Whether the input `drawn` replays draws a value in a region zone (decision 91).
    private boolean drewRegionZones(TypedChoices drawn) {
      var source = new Source(Choices.replay(drawn));
      try {
        for (var domain : spec.draws()) {
          source.draw(domain);
        }
      } catch (RuntimeException e) {
        return false;
      }
      return source.drewRegionZones();
    }

    /// The failure's first line: what failed, after how many tries, and the seed.
    private String header(Found found, Shrunk outcome) {
      if (found.by() == By.TOKEN) {
        // its seed drew nothing
        return caller.shown() + " " + found.how();
      }
      var hex = Settings.hex(found.seed());
      if (outcome.flaky() && found.how().equals(SAVED)) {
        return Plain.format(
            "%s %s, then passed when it ran again (seed %s)", caller.shown(), SAVED, hex);
      }
      return outcome.flaky()
          ? Plain.format(
              "%s failed on try %,d, then passed when that input ran again (seed %s)",
              caller.shown(), found.tried(), hex)
          : Plain.format("%s %s (seed %s)", caller.shown(), found.how(), hex);
    }

    private String report(Found found, Shrunk outcome, Shown shown, @Nullable String tzdb) {
      var header = header(found, outcome);
      var noSourceForm =
          Plain.format(
              ".seed(%s)  // no source form for this input", Settings.literal(found.seed()));
      var traced = outcome.last().failure() instanceof Traced steps ? steps.trace() : null;
      var key = key(traced != null, outcome.shrunk());
      int width = Report.width();
      var facts = facts(key, shown, shown.input(), pinned(shown.pin(), traced, noSourceForm));
      if (Report.stacks(facts, width)) {
        facts = stacked(key, shown, traced, noSourceForm);
      }
      if (tzdb != null) {
        facts = withTzdb(facts, tzdb);
      }
      var warnings = warnings(found, outcome);
      facts = withReplay(withAmbient(facts, warnings, outcome), found, shown);
      unnamed(shown.anyOf()).ifPresent(warnings::add);
      return Report.block(header, facts, warnings, width) + statistics(found);
    }

    /// `facts` with the replay line before the rerun line, where the pin or the seed can't bring
    /// the input back: it has no source form, or a pin can't give its locale and zone; or it came
    /// from what this machine kept, a search or a token; or on every failure when that's asked for.
    /// A token's failure names no seed to pin, as none drew it.
    private List<Fact> withReplay(List<Fact> facts, Found found, Shown shown) {
      boolean pins =
          shown.pin().isPresent() && facts.stream().anyMatch(fact -> fact.key().equals("pin it"));
      boolean always = Settings.printsTokens();
      var token = shown.token().filter(text -> always || text.length() <= Token.SHOWN_AT_MOST);
      if (token.isEmpty() || (pins && found.by() == By.SEED && !always)) {
        return facts;
      }
      var with = new ArrayList<>(facts);
      if (!pins && found.by() == By.TOKEN) {
        with.removeIf(fact -> fact.key().equals("pin it"));
      }
      int at = with.size() - (shown.rerun().isPresent() ? 1 : 0);
      with.add(at, new Fact(Report.REPLAY, Host.replay(command, token.get())));
      return with;
    }

    /// `facts` with the locale and zone the shrunk try ran under, where it needs other than the
    /// plain ones a pin runs under, and a `!` line saying so (decision 162).
    private List<Fact> withAmbient(List<Fact> facts, List<String> warnings, Shrunk outcome) {
      var ambient = ambient(outcome.last().drawn());
      if (ambient == null || ambient.plain()) {
        return facts;
      }
      warnings.add(
          Plain.format(
              "a pin runs under Locale.ROOT and UTC, and this fails under %s and %s: the saved"
                  + " counterexample replays them",
              ambient.localeShown(), ambient.zone().getId()));
      return withAmbient(facts, ambient);
    }

    /// The `!` lines: a flaky input, and a counterexample saved under another tz database (decision
    /// 91).
    private static List<String> warnings(Found found, Shrunk outcome) {
      var warnings = new ArrayList<String>();
      if (outcome.flaky()) {
        warnings.add(FLAKY);
      }
      var savedUnder = found.savedUnder();
      if (savedUnder != null && !savedUnder.equals(ZoneDomain.tzdb())) {
        warnings.add(found.by() == By.TOKEN ? otherTzdbOfToken(savedUnder) : otherTzdb(savedUnder));
      }
      return warnings;
    }

    /// `facts` with the locale and zone a try ran under in place of the pin line, which can't give
    /// them (decision 162).
    private static List<Fact> withAmbient(List<Fact> facts, Ambient.Drawn ambient) {
      var with = new ArrayList<Fact>();
      for (var fact : facts) {
        if (fact.key().equals("pin it")) {
          with.add(new Fact("locale", ambient.localeShown()));
          with.add(new Fact("zone", ambient.zone().getId()));
        } else {
          with.add(fact);
        }
      }
      return with;
    }

    /// `facts` with the tz database's version before the pin line (decision 91).
    private static List<Fact> withTzdb(List<Fact> facts, String tzdb) {
      var with = new ArrayList<>(facts);
      int pin = 0;
      while (pin < with.size() && !with.get(pin).key().equals("pin it")) {
        pin++;
      }
      with.add(pin, new Fact(TZDB, tzdb));
      return with;
    }

    /// The facts stacked, each value four spaces in, so a value too wide for that breaks over
    /// lines: the pin, and a plain property's input, a stateful test's steps being a line each
    /// already.
    private List<Fact> stacked(
        String key, Shown shown, @Nullable Played traced, String noSourceForm) {
      int width = Report.width();
      var pin =
          pinned(
              traced != null
                  ? traced.pin(shown.show(), width - 4)
                  : shown.show().example(shown.values(), drawNames(), width - 4),
              traced,
              noSourceForm);
      var input = traced != null ? shown.input() : input(shown.values(), shown.said(), width - 4);
      return facts(key, shown, input, pin);
    }

    private Map<String, Object> failedEvent(
        Found found, Shrunk outcome, Shown shown, String report) {
      var failure = Objects.requireNonNull(outcome.last().failure());
      var event = event("property-failed");
      // the saved file's id, kept from the first save (decision 67)
      event.put("id", new Store(settings.dir()).id(caller.id(), outcome.last().drawn()));
      event.put("tries", found.tried());
      event.put("discarded", found.discarded());
      event.put("shrinkSteps", outcome.steps());
      event.put("fromCorpus", found.fromCorpus());
      event.put("seed", Settings.hex(found.seed()));
      event.put("shrunk", outcome.shrunk());
      event.put("flaky", outcome.flaky());
      event.put("counterexample", counterexample(shown.input(), shown.values()));
      event.put("pin", shown.pin().orElse(null));
      event.put("failsForAny", shown.anyOf());
      event.put("rerun", shown.rerun().orElse(null));
      shown.token().ifPresent(token -> event.put("token", token));
      event.put("assertion", failure.getMessage());
      event.put("location", location(failure));
      event.put("statistics", found.counts());
      putSizes(event, found.sizes());
      event.put("durationMs", (System.nanoTime() - started) / 1_000_000);
      event.put("rendered", report);
      return event;
    }

    private Map<String, Object> counterexample(String text, Object[] values) {
      var parts = new ArrayList<Map<String, Object>>();
      for (int i = 0; i < values.length; i++) {
        var part = new LinkedHashMap<String, Object>();
        part.put("name", names.get(i));
        // as it is, for a program: a number at its bound in decimal (decision 188)
        part.put("text", show().raw().value(values[i]));
        parts.add(part);
      }
      var out = new LinkedHashMap<String, Object>();
      out.put("text", text);
      out.put("values", parts);
      return out;
    }

    /// Where the check failed: the first frame in the test's class, by its file and line.
    private @Nullable Map<String, Object> location(Throwable failure) {
      for (var frame : failure.getStackTrace()) {
        if (frame.getClassName().startsWith(caller.type().getName())
            && frame.getFileName() != null) {
          var out = new LinkedHashMap<String, Object>();
          var pkg = caller.type().getPackageName();
          out.put("path", (pkg.isEmpty() ? "" : pkg.replace('.', '/') + "/") + frame.getFileName());
          out.put("line", frame.getLineNumber());
          return out;
        }
      }
      return null;
    }

    /// A failure's statistics, under it: the classify table and the sizes, if it classified.
    private static String statistics(Found found) {
      if (found.counts().isEmpty()) {
        return "";
      }
      return "\n\n"
          + Statistics.table(found.counts(), Math.max(1, found.tried()))
          + sizesTable(found.sizes());
    }

    /// The sizes table under the classify one, a blank line between; none without sizes.
    private static String sizesTable(Map<String, Sizes.Percentiles> sizes) {
      if (sizes.isEmpty()) {
        return "";
      }
      return "\n\n" + Statistics.sizes(rows(sizes));
    }

    /// Each row's percentiles, as the table takes them.
    private static Map<String, int[]> rows(Map<String, Sizes.Percentiles> sizes) {
      var rows = new LinkedHashMap<String, int[]>();
      sizes.forEach(
          (label, said) -> rows.put(label, new int[] {said.p50(), said.p90(), said.p99()}));
      return rows;
    }

    /// The event's `sizes`, each row's percentiles, when any sized value was drawn.
    private static void putSizes(Map<String, Object> event, Map<String, Sizes.Percentiles> sizes) {
      if (sizes.isEmpty()) {
        return;
      }
      var out = new LinkedHashMap<String, Object>();
      sizes.forEach((label, said) -> {
        var row = new LinkedHashMap<String, Object>();
        row.put("p50", said.p50());
        row.put("p90", said.p90());
        row.put("p99", said.p99());
        out.put(label, row);
      });
      event.put("sizes", out);
    }

    /// Values as the test's own class names their types.
    private Show show() {
      return Show.in(caller.type());
    }

    /// The key of what failed: the counterexample, or a stateful test's steps; `shrunk` when
    /// shrinking made it smaller.
    private static String key(boolean steps, boolean shrunk) {
      var what = steps ? "steps" : "counterexample";
      return shrunk ? "shrunk " + what : what;
    }

    /// The pin line's fact: the pin, or the seed when there's no source form. A pin that calls a
    /// step builder's methods notes their import; one that names its steps by name, that typed pins
    /// come from a step builder.
    private static Fact pinned(Optional<String> pin, @Nullable Played traced, String noSourceForm) {
      return new Fact("pin it", pin.orElse(noSourceForm), pin.isPresent() ? note(traced) : "");
    }

    /// `import static bank.BankingStep.*`, or that typed pins come from a step builder.
    private static String note(@Nullable Played traced) {
      if (traced == null) {
        return "";
      }
      var imports = traced.imports();
      if (imports.isPresent()) {
        return "import static " + imports.get() + ".*";
      }
      return traced.byName() ? TYPED_PINS : "";
    }

    private List<Fact> facts(String key, Shown shown, String input, Fact pin) {
      var facts = new ArrayList<Fact>();
      facts.add(fact(key, input, shown.values()));
      if (!shown.anyOf().isEmpty()) {
        facts.add(new Fact(FAILS_FOR_ANY, String.join(", ", shown.anyOf())));
      }
      facts.add(pin);
      shown.rerun().ifPresent(line -> facts.add(new Fact(Report.RERUN, line)));
      return facts;
    }

    /// What failed, as `key` names it, noting the components of each record in a counterexample; a
    /// stateful test's steps have no note.
    private Fact fact(String key, String input, Object[] values) {
      var note = key.endsWith("steps") ? "" : show().recordShapes(values).orElse("");
      return new Fact(key, input, note);
    }

    /// The values by name, `a = 1, b = "x"`, a draw with no name bare.
    private String input(Object[] values) {
      return input(values, List.of());
    }

    /// [#input(Object\[\])], each draw as `said` says it, where it says one (decisions 192 and
    /// 193).
    private String input(Object[] values, List<Explain.Said> said) {
      return input(values, said, Integer.MAX_VALUE);
    }

    /// [#input(Object\[\], List)], a value too wide for `width` broken over lines; then each value
    /// has a line of its own.
    private String input(Object[] values, List<Explain.Said> said, int width) {
      var parts = new ArrayList<String>();
      for (int i = 0; i < values.length; i++) {
        var drawn = names.get(i);
        var name = drawn == null ? "" : drawn + " = ";
        var each = i < said.size() ? said.get(i) : Explain.Said.PLAIN;
        var relation = each.relation();
        parts.add(
            name
                + (relation != null
                    ? relation
                    : show().value(values[i], each.elided(), name.length(), width)));
      }
      var flat = String.join(", ", parts);
      // a value is only broken where it's already too wide, so what fits holds no broken one
      return flat.length() <= width ? flat : String.join(",\n", parts);
    }

    /// The draws' names, by `.named` or as the check's parameters are named; null if none.
    private List<@Nullable String> drawNames() {
      return names;
    }

    private Object[] draw(Choices choices) {
      return draw(new Source(choices));
    }

    private Object[] draw(Source source) {
      var values = new Object[spec.draws().size()];
      for (int i = 0; i < values.length; i++) {
        source.drawing(i);
        values[i] = source.draw(Spans.Label.DRAW, spec.draws().get(i));
      }
      return values;
    }

    private Attempt attempt(Choices choices) {
      return attempt(choices, null);
    }

    /// A try, not run when its drawn choices are one of `skip`'s.
    private Attempt attempt(Choices choices, @Nullable Set<TypedChoices> skip) {
      return attemptUnless(
          drawn ->
              skip != null && !skip.isEmpty() && skip.contains(drawn.drawn()) ? DUPLICATE : null,
          choices);
    }

    /// A try, not run when `unready` says what discards its drawn choices.
    private Attempt attemptUnless(Unready unready, Choices choices) {
      Object[] values;
      Ambient.@Nullable Drawn ambient = null;
      var source = new Source(choices);
      long start = System.nanoTime();
      try {
        values = draw(source);
        if (spec.ambient()) {
          ambient = Ambient.draw(source);
        }
      } catch (Source.Rejected e) {
        return discarded(choices, e.by);
      } catch (Choices.Overrun e) {
        return discarded(choices, "the byte buffer");
      } finally {
        var drawing = DRAWING.get();
        if (drawing != null) {
          drawing[0] = System.nanoTime() - start;
        }
      }
      var by = unready.by(choices);
      return by != null ? discarded(choices, by) : run(choices, values, source.written(), ambient);
    }

    /// The check on `values`, under `ambient`'s locale and zone when the property is `.ambient()`
    /// (decision 162).
    private void body(Ambient.@Nullable Drawn ambient, Object[] values) throws Throwable {
      if (ambient != null) {
        Ambient.under(ambient, spec.body(), values);
      } else {
        spec.body().run(values);
      }
    }

    /// The locale and zone the try `drawn` replays ran under; none unless ambient.
    private Ambient.@Nullable Drawn ambient(TypedChoices drawn) {
      if (!spec.ambient()) {
        return null;
      }
      var source = new Source(Choices.replay(drawn));
      try {
        draw(source);
        return Ambient.draw(source);
      } catch (RuntimeException e) {
        return null;
      }
    }

    /// The check on `values`, drawn from `choices`; a failure keeps how to write the values a
    /// domain said how to write, for the steps a stateful test's failure names.
    private Attempt run(
        Choices choices,
        Object[] values,
        IdentityHashMap<Object, Supplier<String>> written,
        Ambient.@Nullable Drawn ambient) {
      try {
        body(ambient, values);
        return new Attempt(choices.drawn(), null, null);
      } catch (Source.Rejected e) {
        return discarded(choices, e.by);
      } catch (Choices.Overrun e) {
        return discarded(choices, "the byte buffer");
      } catch (Throwable failure) {
        return aborted(failure)
            ? discarded(choices, "assumeTrue()")
            : new Attempt(choices.drawn(), null, failure, written);
      }
    }
  }

  /// Whether `now` is past `deadline`, both as [System#nanoTime] reads them, which may wrap round:
  /// not at it.
  static boolean past(long deadline, long now) {
    return now - deadline > 0;
  }

  /// The corpus entries and random tries of one run, in turn, and what they have counted so far: up
  /// to `limit` counted tries, or until the budget runs out.
  private static final class Tries {
    final Run run;
    final List<Corpus.Entry> entries;
    final SplittableRandom random;
    final int stale;
    int limit;
    final long deadline;
    final Set<TypedChoices> replayed = new HashSet<>();
    final Map<String, Integer> discards = new LinkedHashMap<>();
    final Map<String, Integer> counts = new LinkedHashMap<>();

    /// The sizes the counted tries drew (decision 100).
    final Sizes sizes = new Sizes();

    /// The sizes this try draws, added once it ran.
    private List<Sizes.Drawn> drawnSizes = Sizes.forATry();

    final Map<String, Double> required = new LinkedHashMap<>();
    final long[] drawing = new long[3];
    final Health health;

    /// The best-scoring tries so far, for `target`: set once the run knows its seed.
    Targeting targeting = new Targeting(new SplittableRandom(0));

    int discarded;
    int fromCorpus;
    int duplicates;

    /// Whether so many random inputs were ones a corpus entry already ran that no more are drawn.
    private boolean onlyDuplicates;

    int next;
    boolean ranOut;
    int tried = 1;

    /// Where the last try came from, as the measuring log says: corpus:<entry> or random.
    String by = "random";

    /// Every value the draws can take, run once each in place of random tries, if they're few.
    final @Nullable List<TypedChoices> every;

    /// The search over every state its steps reach, run in place of random tries, if it's asked
    /// for.
    final @Nullable StateSearch states;

    /// The first run of that search to fail past the way it was asked to take, if one has.
    private @Nullable Attempt brokeOnAWalk;

    /// How many of [#every] have run.
    int ofEvery;

    /// How many tries were targeted changes of a best try, not drawn afresh.
    int targeted;

    Tries(
        Run run,
        List<Corpus.Entry> entries,
        SplittableRandom random,
        @Nullable List<TypedChoices> every) {
      this.run = run;
      this.entries = entries;
      this.random = random;
      this.every = every;
      var places = run.spec().places();
      this.states = places == null ? null : new StateSearch(places, run.show(), places.most());
      var settings = run.settings();
      this.stale =
          (int) entries.stream().filter(entry -> entry.staleUnder(run.fingerprint())).count();
      // in the pr profile every entry runs, then the random tries; else entries count among them,
      // but with no tries asked for, as a replay asks, every entry runs and nothing new (decision
      // 53)
      this.limit =
          places != null
              ? (int) Math.min(Integer.MAX_VALUE, entries.size() + StateSearch.limit(places.most()))
              : every != null
                  ? entries.size() + every.size()
                  : settings.corpusCounts() && settings.tries() > 0
                      ? settings.tries()
                      : entries.size() + settings.tries();
      this.deadline =
          settings.budget().map(budget -> run.started() + budget.toNanos()).orElse(Long.MAX_VALUE);
      this.health = new Health(run.spec().allowed());
    }

    /// Every try, until one fails, which throws, or the limit or the budget is reached.
    void run(Store store, Optional<Corpus> corpus, long seed) {
      while (!over()) {
        var labels = new LinkedHashMap<String, Boolean>();
        var scores = new LinkedHashMap<String, Double>();
        var attempt = visited(next(labels, scores), seed);
        if (attempt == null || uncounted(attempt, seed)) {
          continue;
        }
        ran(attempt, labels, scores);
        later(attempt, store, corpus, seed);
        if (attempt.failed()) {
          failed(store, corpus, attempt, seed);
        }
        run.ran().determinism.passed(tried, attempt.drawn());
        tried++;
      }
    }

    /// Whether a run doesn't count as a try: it was discarded, or a corpus entry already ran it.
    private boolean uncounted(Attempt attempt, long seed) {
      counted(attempt, seed);
      if (DUPLICATE.equals(attempt.by())) {
        onlyDuplicates = tooManyDuplicates();
        return true;
      }
      if (attempt.discarded()) {
        discard(attempt, seed);
        return true;
      }
      return false;
    }

    /// Whether there's nothing more to try: the limit or the budget was reached, or all there is
    /// ran. A search over every state keeps to its own limit, but for the runs that show why it
    /// stops.
    private boolean over() {
      return onlyDuplicates
          || (states == null && tried > limit)
          || everyRan()
          || replayIsOver()
          || outOfTime();
    }

    /// Tells the search over every state, if there is one, how the run it asked for went: the
    /// attempt, or null where it failed past what it was asked for, which the search leaves for a
    /// shorter run. A run that walked on counts as one for each way it took.
    private @Nullable Attempt visited(Attempt ran, long seed) {
      if (states == null || !by.equals("every")) {
        return ran;
      }
      // that run did fail, whether or not it does now
      var attempt = states.breaking() ? Objects.requireNonNull(brokeOnAWalk) : ran;
      try {
        boolean failed = attempt.failed();
        int ways = failed ? states.failed(attempt.drawn()) : states.went(attempt.drawn());
        tried += ways;
        if (failed && ways > 0) {
          brokeOnAWalk = brokeOnAWalk == null ? attempt : brokeOnAWalk;
          attempt = null;
        }
        return attempt;
      } catch (StateSearch.Stopped stopped) {
        var message = stopped.message(run.caller().shown(), Report.width());
        inconclusive(new Ended(Inconclusive.STATES, List.of(), message), seed);
        throw new IllegalStateException(message, stopped);
      }
    }

    /// A try that ran, kept for a [Later] check to run again; if it failed, the check is made
    /// first, so a try before it, or a step of its own, that fails the check fails the property.
    private void later(Attempt attempt, Store store, Optional<Corpus> corpus, long seed) {
      var later = run.spec().later();
      if (later == null) {
        return;
      }
      run.ran().tries.add(attempt.drawn());
      if (attempt.failed() && later.failed()) {
        again(store, corpus, seed);
      }
    }

    /// The tries that ran, run again in order, now a [Later] check judges each as it runs: the
    /// first to fail fails the property. One that fails nothing now, though it failed the check, is
    /// flaky.
    void again(Store store, Optional<Corpus> corpus, long seed) {
      var ran = List.copyOf(run.ran().tries);
      for (int index = 0; index < ran.size(); index++) {
        tried = index + 1;
        var attempt = run.attempt(Choices.replay(ran.get(index)));
        if (attempt.failed()) {
          failed(store, corpus, attempt, seed);
        }
      }
      tried = ran.size() + 1;
      var message =
          Plain.format(
              "%s: a step its runs took failed once they all ran, but no run fails when run"
                  + " again: %s",
              run.caller().shown(), FLAKY);
      inconclusive(new Ended(Inconclusive.FLAKY, List.of(), message), seed);
      throw new AssertionError(message);
    }

    /// The tries that ran and passed, and those discarded, so far.
    Counted counted() {
      return new Counted(tried - 1, discarded);
    }

    /// Writes the event of a run these tries ended with no counterexample.
    void inconclusive(Ended ended, long seed) {
      run.inconclusive(ended, seed, counted());
    }

    /// A try that ran: its labels counted, its scores kept if they're the best so far.
    private void ran(Attempt attempt, Map<String, Boolean> labels, Map<String, Double> scores) {
      targeted += by.equals("targeted") ? 1 : 0;
      labels.forEach((label, held) -> counts.merge(label, held ? 1 : 0, Integer::sum));
      sizes.add(drawnSizes);
      targeting.scored(scores, attempt.drawn());
    }

    /// The sizes the counted tries drew, each row by its draw's name.
    Map<String, Sizes.Percentiles> sizes() {
      return sizes.rows(run::drawName);
    }

    /// Whether every value or every state is run, so nothing is drawn at random.
    boolean exact() {
      return every != null || states != null;
    }

    /// The tries drawn at random so far: none when every value ran in their place, and not the
    /// targeted ones, which change a best try rather than draw afresh.
    int drawn() {
      return exact() ? 0 : tried - 1 - fromCorpus - targeted;
    }

    /// Whether every value of a small domain has run, or every state been visited, the entries
    /// having run before either.
    private boolean everyRan() {
      if (states != null) {
        return states.done();
      }
      return every != null && next >= entries.size() && ofEvery >= every.size();
    }

    /// Whether a replay, tries 0, has run every corpus entry: it draws nothing new, so a discarded
    /// entry's place isn't taken by a random try (decision 53).
    private boolean replayIsOver() {
      return !exact() && run.settings().tries() == 0 && next >= entries.size();
    }

    /// Whether the budget has run out: never before a try has run, as a pass must have checked
    /// something (decision 213).
    private boolean outOfTime() {
      ranOut = tried > 1 && past(deadline, System.nanoTime());
      if (ranOut && states != null && states.breaks()) {
        // a run failed on a walk, so that's still how it ends
        ranOut = false;
      }
      return ranOut;
    }

    /// Counts a random input a corpus entry already ran, which isn't run again or counted, and
    /// whether there have been too many.
    private boolean tooManyDuplicates() {
      return ++duplicates > limit * DISCARDS_PER_TRY;
    }

    /// A random draw, for the health checks, judged once their window is full.
    private void counted(Attempt attempt, long seed) {
      if (!by.equals("random") || DUPLICATE.equals(attempt.by())) {
        return;
      }
      health.count(attempt.drawn().values().length, attempt.discarded(), drawing);
      if (health.full()) {
        healthy(seed);
      }
    }

    /// The tries the property asks for. Where they end before the health checks' window is full,
    /// the checks are judged on the draws there were.
    void start(Store store, Optional<Corpus> corpus, long seed) {
      run(store, corpus, seed);
      if (health.waiting()) {
        healthy(seed);
      }
    }

    /// Judges the health checks once, failing the run on any it fails (decision 46).
    void healthy(long seed) {
      var failed = health.judge();
      health.slow(run.caller().shown(), seed, run.rerun(seed)).ifPresent(System.err::println);
      if (!failed.isEmpty()) {
        var header =
            Plain.format(
                "%s failed a health check (seed %s)", run.caller().shown(), Settings.hex(seed));
        var message = Health.failure(header, failed, run.rerun(seed));
        var names = failed.stream().map(Fact::key).toList();
        inconclusive(new Ended(Inconclusive.HEALTH_CHECK, names, message), seed);
        throw new IllegalStateException(message);
      }
    }

    /// The next try: a corpus entry while there are any, then a random input.
    private Attempt next(Map<String, Boolean> labels, Map<String, Double> scores) {
      LABELS.set(labels);
      drawnSizes = Sizes.forATry();
      SIZES.set(drawnSizes);
      TARGETS.set(scores);
      REQUIRED.set(required);
      java.util.Arrays.fill(drawing, 0);
      DRAWING.set(drawing);
      try {
        return sourced();
      } finally {
        LABELS.remove();
        SIZES.remove();
        TARGETS.remove();
        REQUIRED.remove();
        DRAWING.remove();
      }
    }

    /// The try itself: a corpus entry while there are any, then each value of a small domain, or a
    /// targeted change of the best-scoring try, or a random input.
    private Attempt sourced() {
      if (next < entries.size()) {
        var entry = entries.get(next++);
        by = "corpus:" + entry.hash();
        replayed.add(entry.choices());
        fromCorpus++;
        return run.attempt(Choices.replay(entry.choices()), null);
      }
      if (states != null) {
        by = "every";
        // the search needs each run it asks for, whatever ran before
        return run.attempt(states(states), null);
      }
      if (every != null) {
        by = "every";
        return run.attempt(Choices.replay(every.get(ofEvery++)), replayed);
      }
      if (targeting.started() && tried > limit / 4) {
        by = "targeted";
        return run.attempt(Choices.replay(targeting.next()), replayed);
      }
      by = "random";
      return run.attempt(Choices.random(random.split()), replayed);
    }

    /// The run `states` asks for next, which it may follow: a label a run marks needs each to take
    /// one way.
    private Choices states(StateSearch states) {
      var next = states.next();
      return states.follows(counts.isEmpty()) ? Choices.followed(next) : Choices.replay(next);
    }

    /// Whether the try that's running is a corpus entry's.
    private boolean entry() {
      return by.startsWith("corpus:");
    }

    private void discard(Attempt attempt, long seed) {
      discards.merge(Objects.requireNonNull(attempt.by()), 1, Integer::sum);
      if (++discarded > (long) limit * DISCARDS_PER_TRY) {
        var most = most(discards);
        var message = run.gaveUp(most, discarded, tried - 1);
        inconclusive(new Ended(Inconclusive.GAVE_UP, List.of(most.getKey()), message), seed);
        throw new IllegalStateException(message);
      }
    }

    private void failed(Store store, Optional<Corpus> corpus, Attempt attempt, long seed) {
      var how = Plain.format("failed after %,d %s", tried, tried == 1 ? "try" : "tries");
      run.log("failed", tried, by, this);
      run.fail(
          store,
          corpus,
          new Found(
              attempt,
              seed,
              entry() ? By.KEPT : By.SEED,
              how,
              tried,
              discarded,
              counts,
              sizes(),
              entry(),
              null));
    }
  }

  /// What discarded the most tries, and how many.
  private static Map.Entry<String, Integer> most(Map<String, Integer> discards) {
    return discards.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow();
  }

  /// Why a property failed though no input broke its check, as its event says it (decision 218).
  enum Inconclusive {
    /// It failed a health check (decision 46).
    HEALTH_CHECK("healthCheck"),
    /// It discarded ten tries for each it was to check.
    GAVE_UP("gaveUp"),
    /// A label `require` asked for was too rare, or untold with `PROPTASTIC_INCOMPLETE=fail`.
    COVERAGE("coverage"),
    /// A model's outcome or a spec's action never came up, or came up though `.unreachable`.
    OUTCOMES("outcomes"),
    /// A check made once the tries ran failed, and no try fails when it runs again.
    FLAKY("flaky"),
    /// It couldn't visit every state, or two runs to one state went on from it differently.
    STATES("states");

    private final String json;

    Inconclusive(String json) {
      this.json = json;
    }
  }

  /// How a property failed with no counterexample: why, the names of what it's about, and the
  /// failure's whole message.
  private record Ended(Inconclusive why, List<String> names, String message) {}

  /// How many tries ran and passed, and how many were discarded.
  private record Counted(int tries, int discarded) {}

  /// `seed`, `(seed 0x5eed)`, to follow a count of tries, and `rerun`, a line of its own, to end a
  /// failure that a check after the tries makes.
  record Again(String seed, String rerun) {}

  /// A pass, its event not yet written: what ran the property adds what it knows, how sure the pass
  /// is and of what, and any model it followed, then writes it.
  static final class Passed {
    private final int drawn;
    private final @Nullable Map<String, Object> event;
    private final Run run;

    /// The seed the random tries were drawn from; none for a fuzz search's, which claims no pass.
    private final @Nullable Long seed;

    private final Counted counted;

    /// Whether the property ran one input alone, a replay token's, and has said so: a pass that
    /// claims nothing of what its tries reached.
    private boolean replayed;

    /// What a replay token's input passed leaves, its event written.
    private static Passed replayed(Run run) {
      var passed = new Passed(0, null, run, null, new Counted(0, 0));
      passed.replayed = true;
      return passed;
    }

    boolean replayed() {
      return replayed;
    }

    private Passed(
        int drawn,
        @Nullable Map<String, Object> event,
        Run run,
        @Nullable Long seed,
        Counted counted) {
      this.drawn = drawn;
      this.event = event;
      this.run = run;
      this.seed = seed;
      this.counted = counted;
    }

    /// No pass after all: `outcome`, a model's or a spec's action, never came up, or came up though
    /// it was said to be unreachable, as `message` says. Its event is written, but for a fuzz
    /// search's, which claims nothing.
    AssertionError unmet(String outcome, String message) {
      if (seed != null) {
        run.inconclusive(
            new Ended(Inconclusive.OUTCOMES, List.of(outcome), message), seed, counted);
      }
      return new AssertionError(message);
    }

    /// How a check made after the tries, such as a model's outcome that never came up, says how to
    /// see it again: the seed the tries were drawn from, and the rerun line where the host's
    /// command is known. Nothing for a fuzz search's, which has no one seed.
    Again again() {
      if (seed == null) {
        return new Again("", "");
      }
      var rerun = run.rerun(seed).map(line -> "\n  rerun: " + line).orElse("");
      return new Again(Plain.format(" (seed %s)", Settings.hex(seed)), rerun);
    }

    /// How sure the pass is, counted in `unit`: `howSure`, the numbers the `how sure:` line is
    /// worked from, when a try was drawn at random.
    Passed counted(HowSure.Unit unit) {
      if (drawn > 0 && event != null) {
        var sure = new LinkedHashMap<String, Object>();
        sure.put("passed", drawn);
        sure.put("unit", unit.json);
        sure.put("bound", HowSure.bound(drawn));
        event.put("howSure", sure);
      }
      return this;
    }

    /// `field`, as what ran the property knows it.
    Passed with(String field, Object value) {
      if (event != null) {
        event.put(field, value);
      }
      return this;
    }

    /// Writes the event; then the random tries it passed, what a pass may claim of the inputs
    /// drawn.
    int write() {
      if (event != null) {
        Events.write(run.settings().dir(), run.caller().id(), event);
      }
      return drawn;
    }
  }

  /// A try that something discarded, `by` saying what.
  private static Attempt discarded(Choices choices, String by) {
    return new Attempt(choices.drawn(), by, null);
  }

  /// Appends `text` to a measuring aid's file; a write that fails never fails a test.
  private static void append(Path file, CharSequence text) {
    try {
      Files.writeString(file, text, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    } catch (IOException e) {
      // a measuring aid never fails a test
    }
  }

  /// JUnit's and opentest4j's own assumptions discard a try too.
  private static boolean aborted(Throwable failure) {
    var name = failure.getClass().getName();
    return name.equals("org.opentest4j.TestAbortedException")
        || name.equals("org.junit.AssumptionViolatedException");
  }
}
