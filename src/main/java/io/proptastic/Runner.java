package io.proptastic;

import io.proptastic.core.Caller;
import io.proptastic.core.Choices;
import io.proptastic.core.Corpus;
import io.proptastic.core.Events;
import io.proptastic.core.Host;
import io.proptastic.core.Names;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Report;
import io.proptastic.core.Report.Fact;
import io.proptastic.core.Settings;
import io.proptastic.core.Show;
import io.proptastic.core.Shrinker;
import io.proptastic.core.Statistics;
import io.proptastic.core.Store;
import java.io.Serializable;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.SplittableRandom;
import org.jspecify.annotations.Nullable;

/**
 * Runs one property: its examples, then a saved failure, then its corpus entries, then random
 * inputs, {@code tries} in all (corpus entries count, except in the {@code pr} profile). On a
 * failure it shrinks the choice sequence and throws a {@link PropertyFailure}: the check's own
 * message, then proptastic's report of the smallest input and the line that pins it.
 */
final class Runner {
  private Runner() {}

  /** The check, given the drawn values in order. */
  @FunctionalInterface
  interface Body {
    void run(Object[] values) throws Throwable;
  }

  /** A pinned example: its values, and where it came from if {@code .via} said. */
  // Never compared or hashed, only carried from where it is made to where it is read: equality by
  // the arrays' identity, which the check warns of, is never asked.
  @SuppressWarnings("ArrayRecordComponent")
  record Example(Object[] values, @Nullable String via) {}

  /** What a chain said. */
  record Spec(
      List<Domain<?>> draws,
      List<Example> examples,
      int tries,
      OptionalLong seed,
      Optional<String> id,
      Serializable check,
      Body body) {}

  /**
   * How one try went: {@code failure} is null unless it failed, and {@code by} says what discarded
   * it, if something did.
   */
  // Never compared or hashed, only carried from where it is made to where it is read: equality by
  // the arrays' identity, which the check warns of, is never asked.
  @SuppressWarnings("ArrayRecordComponent")
  record Attempt(long[] drawn, long[] bounds, @Nullable String by, @Nullable Throwable failure) {
    boolean failed() {
      return failure != null;
    }

    boolean discarded() {
      return by != null;
    }
  }

  /** What a random try is marked with when a corpus entry already ran its input. */
  static final String DUPLICATE = "a corpus entry";

  /** At most this many discarded tries per counted one before the property gives up. */
  static final int DISCARDS_PER_TRY = 10;

  /** The labels {@code classify} marks in the try that's running, if one is. */
  static final ThreadLocal<Map<String, Boolean>> LABELS = new ThreadLocal<>();

  static void check(Spec spec) {
    var caller = Caller.find();
    var command = Host.command(caller);
    var settings = Settings.fromSystem(spec.tries(), spec.seed(), command);
    var names = Names.of(spec.check(), spec.draws().size());
    var shape = String.join(",", spec.draws().stream().map(Domain::shape).toList());
    var key = Corpus.key(caller.type().getName(), caller.signature(), spec.id());
    new Run(
            caller,
            command,
            settings,
            spec,
            names,
            System.nanoTime(),
            key,
            shape,
            Corpus.fingerprint(shape))
        .go();
  }

  private record Run(
      Caller caller,
      Optional<String> command,
      Settings settings,
      Spec spec,
      Optional<List<String>> names,
      long started,
      String key,
      String shape,
      String fingerprint) {

    /** The property as events name it: {@code ShowcaseTest#sortKeepsSize}. */
    String property() {
      return caller.type().getSimpleName() + "#" + caller.name();
    }

    void go() {
      examples();
      var store = new Store(settings.dir());
      var counts = new LinkedHashMap<String, Integer>();
      if (settings.replay()) {
        var saved = store.load(caller.id());
        if (saved.isPresent()) {
          var attempt = attempt(Choices.replay(saved.get().choices()));
          if (attempt.failed()) {
            fail(
                store,
                Optional.empty(),
                attempt,
                saved.get().seed(),
                "failed on its saved counterexample",
                0,
                0,
                counts,
                false);
          }
          store.delete(caller.id());
        }
      }
      long seed = settings.seed().orElseGet(() -> new SecureRandom().nextLong() & Long.MAX_VALUE);
      var random = new SplittableRandom(seed * 0x9E3779B97F4A7C15L + caller.signature().hashCode());
      var corpus = settings.corpus().map(root -> Corpus.of(root, key));
      corpus.ifPresent(c -> c.describe(key, fingerprint, shape));
      var entries = corpus.map(Corpus::entries).orElse(List.of());
      var stale = (int) entries.stream().filter(e -> e.staleUnder(fingerprint)).count();
      matrix(entries);
      // in the pr profile every entry runs, then the random tries; else entries count among them
      int limit = settings.corpusCounts() ? settings.tries() : entries.size() + settings.tries();
      var replayed = new HashSet<String>();
      long deadline = settings.budget().map(b -> started + b.toNanos()).orElse(Long.MAX_VALUE);
      var discards = new LinkedHashMap<String, Integer>();
      int discarded = 0;
      int fromCorpus = 0;
      int duplicates = 0;
      int next = 0;
      boolean ranOut = false;
      int tried = 1;
      while (tried <= limit) {
        if (System.nanoTime() - deadline > 0) {
          ranOut = true;
          break;
        }
        var labels = new LinkedHashMap<String, Boolean>();
        LABELS.set(labels);
        Attempt attempt;
        boolean entry = next < entries.size();
        String entryHash = "-";
        try {
          if (entry) {
            var e = entries.get(next++);
            entryHash = e.hash();
            replayed.add(Corpus.typed(e.choices(), e.bounds()));
            fromCorpus++;
            attempt = attempt(Choices.replay(e.choices()), null);
          } else {
            attempt = attempt(Choices.random(random.split()), replayed);
          }
        } finally {
          LABELS.remove();
        }
        if (DUPLICATE.equals(attempt.by())) {
          // a random input a corpus entry already ran: not run again, not counted
          if (++duplicates > limit * DISCARDS_PER_TRY) {
            break;
          }
          continue;
        }
        if (attempt.discarded()) {
          discards.merge(attempt.by(), 1, Integer::sum);
          if (++discarded > limit * DISCARDS_PER_TRY) {
            throw new IllegalStateException(gaveUp(discards, discarded, tried - 1));
          }
          continue;
        }
        labels.forEach((label, held) -> counts.merge(label, held ? 1 : 0, Integer::sum));
        if (attempt.failed()) {
          var how = "failed after %d %s".formatted(tried, tried == 1 ? "try" : "tries");
          log(
              "failed",
              tried,
              fromCorpus,
              entry ? "corpus:" + entryHash : "random",
              entries.size(),
              stale);
          fail(store, corpus, attempt, seed, how, tried, discarded, counts, entry);
        }
        tried++;
      }
      int ran = tried - 1;
      log(ranOut ? "budget" : "passed", ran, fromCorpus, "-", entries.size(), stale);
      var event = Events.event("property-passed", property());
      event.put("tries", ran);
      event.put("discarded", discarded);
      event.put("seed", Settings.hex(seed));
      event.put("corpus", fromCorpus);
      event.put("profile", settings.profile().name().toLowerCase(java.util.Locale.ROOT));
      if (ranOut) {
        event.put("budget", Settings.said(settings.budget().orElseThrow()));
      }
      event.put("statistics", counts);
      event.put("durationMs", (System.nanoTime() - started) / 1_000_000);
      Events.write(settings.dir(), caller.id(), event);
      if (ranOut) {
        System.err.printf(
            "proptastic: %s passed %d of %d %s before its budget of %s ran out%n",
            caller.name(),
            ran,
            limit,
            limit == 1 ? "try" : "tries",
            Settings.said(settings.budget().orElseThrow()));
      }
      if (!counts.isEmpty() && Statistics.onRequest()) {
        System.out.println(Statistics.passed(caller.name(), ran, discarded));
        System.out.println(Statistics.table(counts, Math.max(1, ran)));
      }
    }

    /**
     * One line for a measuring run, if {@code proptastic.log} names a file: the test's class (a
     * mutant's renamed copy names its run), signature, whether failures are recorded (as on a
     * mutant's run), outcome, tries, corpus entries replayed, whether a failure came from the
     * corpus ({@code corpus:<entry>}) or a random try, microseconds, then the corpus key, how many
     * entries it had and how many of them were stale.
     */
    private void log(String outcome, int tries, int fromCorpus, String by, int entries, int stale) {
      settings
          .log()
          .ifPresent(
              file -> {
                var line =
                    String.join(
                            "\t",
                            caller.type().getName(),
                            caller.signature(),
                            settings.record() ? "recording" : "-",
                            outcome,
                            Integer.toString(tries),
                            Integer.toString(fromCorpus),
                            by,
                            Long.toString((System.nanoTime() - started) / 1_000),
                            key,
                            Integer.toString(entries),
                            Integer.toString(stale))
                        + "\n";
                try {
                  java.nio.file.Files.writeString(
                      file,
                      line,
                      java.nio.file.StandardOpenOption.CREATE,
                      java.nio.file.StandardOpenOption.APPEND);
                } catch (java.io.IOException e) {
                  // a measuring aid never fails a test
                }
              });
    }

    /**
     * On a mutant's run that asks for it ({@code proptastic.corpus.matrix} names a file, and {@code
     * proptastic.mutant} the mutant), every entry is tried against the mutant, not only up to the
     * first that fails, and each one's outcome appended to the file: the key, the entry, the
     * mutant, {@code caught}, {@code passed} or {@code discarded}, and {@code stale} or {@code
     * fresh}. That is the entry-by-mutant kill matrix a pruning pass keeps a minimal cover of. The
     * run then goes on as usual.
     */
    private void matrix(List<Corpus.Entry> entries) {
      var file = Settings.matrix();
      var mutant = Settings.mutant();
      if (file.isEmpty() || mutant.isEmpty() || entries.isEmpty()) {
        return;
      }
      var lines = new StringBuilder();
      for (var e : entries) {
        Attempt attempt;
        LABELS.set(new LinkedHashMap<>());
        try {
          attempt = attempt(Choices.replay(e.choices()));
        } finally {
          LABELS.remove();
        }
        var outcome = attempt.failed() ? "caught" : attempt.discarded() ? "discarded" : "passed";
        lines
            .append(
                String.join(
                    "\t",
                    key,
                    e.hash(),
                    mutant.get(),
                    outcome,
                    e.staleUnder(fingerprint) ? "stale" : "fresh"))
            .append('\n');
      }
      try {
        java.nio.file.Files.writeString(
            file.get(),
            lines,
            java.nio.file.StandardOpenOption.CREATE,
            java.nio.file.StandardOpenOption.APPEND);
      } catch (java.io.IOException e) {
        // a measuring aid never fails a test
      }
    }

    /** The error for a property whose assumptions or filters rejected nearly every try. */
    private String gaveUp(Map<String, Integer> discards, int discarded, int checked) {
      var by = discards.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow();
      int total = discarded + checked;
      return ("proptastic: %s gave up after %,d tries: %s rejected %d%% of them (%,d), so only %,d %s checked.\n"
              + "Build values that meet it, in place of discarding the rest: combine domains so every"
              + " value qualifies, as in\n"
              + "  forAll(domain(integers(), integers(), (a, b) -> new Pair(Math.min(a, b), Math.max(a, b))))")
          .formatted(
              caller.name(),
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
        Throwable failure = null;
        try {
          spec.body().run(example.values().clone());
        } catch (Source.Rejected e) {
          // an example the property isn't about: skipped
        } catch (Throwable thrown) {
          failure = aborted(thrown) ? null : thrown;
        }
        if (failure != null) {
          var input = input(example.values());
          var via = example.via() == null ? "" : " (via %s)".formatted(Show.quoted(example.via()));
          var header =
              "%s failed on example %d of %d%s"
                  .formatted(caller.name(), i + 1, examples.size(), via);
          var report =
              Report.block(
                  header, List.of(new Fact("counterexample", input)), List.of(), Report.width());
          var event = Events.event("property-failed", property());
          event.put("example", i + 1);
          event.put("shrunk", false);
          event.put("flaky", false);
          event.put("counterexample", counterexample(input, example.values()));
          event.put("assertion", failure.getMessage());
          event.put("rendered", report);
          Events.write(settings.dir(), caller.id(), event);
          throw PropertyFailure.of(failure, report, "a pinned example failed", input, null);
        }
      }
    }

    private void fail(
        Store store,
        Optional<Corpus> corpus,
        Attempt found,
        long seed,
        String how,
        int tried,
        int discarded,
        Map<String, Integer> counts,
        boolean fromCorpus) {
      var last = found;
      var shrunk = false;
      var flaky = false;
      int steps = 0;
      if (!attempt(Choices.replay(found.drawn())).failed()) {
        // it failed, then passed on the same input: shrinking would chase noise
        flaky = true;
      } else if (settings.shrink()) {
        var result =
            Shrinker.shrink(
                found.drawn(),
                candidate -> {
                  var attempt = attempt(Choices.replay(candidate));
                  return attempt.failed() ? Optional.of(attempt.drawn()) : Optional.empty();
                },
                settings.shrinkBudget());
        var smallest = attempt(Choices.replay(result.choices()));
        if (smallest.failed()) {
          last = smallest;
          shrunk = true;
          steps = result.steps();
        }
      }
      var failure = Objects.requireNonNull(last.failure());
      if (settings.replay()) {
        store.save(caller.id(), seed, last.drawn(), last.bounds());
      }
      // drawn again, as the check may have changed the values it was given
      var values = draw(Choices.replay(last.drawn()));
      var input = input(values);
      if (settings.record() && corpus.isPresent()) {
        // as found: unshrunk on a mutant's run, where shrinking is off
        corpus.get().add(last.drawn(), last.bounds(), input, fingerprint);
      }
      var pin = pin(values);
      var hex = Settings.hex(seed);
      var header =
          flaky
              ? "%s failed on try %d, then passed when that input ran again (seed %s)"
                  .formatted(caller.name(), tried, hex)
              : "%s %s (seed %s)".formatted(caller.name(), how, hex);
      var facts = new ArrayList<Fact>();
      facts.add(new Fact(shrunk ? "shrunk counterexample" : "counterexample", input));
      facts.add(
          new Fact(
              "pin it",
              pin.orElseGet(
                  () ->
                      ".seed(%s)  // no source form for this input"
                          .formatted(Settings.literal(seed)))));
      Optional<String> rerun =
          spec.seed().isPresent()
              ? Optional.empty()
              : command.map(c -> Settings.SEED_ENV + "=" + hex + " " + c);
      rerun.ifPresent(line -> facts.add(new Fact(Report.RERUN, line)));
      var warnings =
          flaky
              ? List.of(
                  "flaky: the same input passed and failed, so the result depends on more than the input:\n"
                      + "time, shared state, threads or iteration order. A pinned example will be flaky too.")
              : List.<String>of();
      var report = Report.block(header, facts, warnings, Report.width());
      if (!counts.isEmpty()) {
        report += "\n\n" + Statistics.table(counts, Math.max(1, tried));
      }
      var event = Events.event("property-failed", property());
      event.put("tries", tried);
      event.put("discarded", discarded);
      event.put("shrinkSteps", steps);
      event.put("fromCorpus", fromCorpus);
      event.put("seed", hex);
      event.put("shrunk", shrunk);
      event.put("flaky", flaky);
      event.put("counterexample", counterexample(input, values));
      event.put("pin", pin.orElse(null));
      event.put("rerun", rerun.orElse(null));
      event.put("assertion", failure.getMessage());
      event.put("location", location(failure));
      event.put("statistics", counts);
      event.put("durationMs", (System.nanoTime() - started) / 1_000_000);
      event.put("rendered", report);
      Events.write(settings.dir(), caller.id(), event);
      var verdict =
          "a property failed after %d %s · seed %s"
              .formatted(tried, tried == 1 ? "try" : "tries", hex);
      throw PropertyFailure.of(failure, report, verdict, input, pin.orElse(null));
    }

    private Map<String, Object> counterexample(String text, Object[] values) {
      var parts = new ArrayList<Map<String, Object>>();
      for (int i = 0; i < values.length; i++) {
        var part = new LinkedHashMap<String, Object>();
        part.put("name", names.isPresent() ? names.get().get(i) : null);
        part.put("text", Show.of(values[i]));
        parts.add(part);
      }
      var out = new LinkedHashMap<String, Object>();
      out.put("text", text);
      out.put("values", parts);
      return out;
    }

    /** Where the check failed: the first frame in the test's class, by its file and line. */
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

    /** The values by name, {@code a = 1, b = "x"}, or bare if javac kept no names. */
    private String input(Object[] values) {
      var parts = new ArrayList<String>();
      for (int i = 0; i < values.length; i++) {
        var shown = Show.of(values[i]);
        parts.add(names.isPresent() ? names.get().get(i) + " = " + shown : shown);
      }
      return String.join(", ", parts);
    }

    private Optional<String> pin(Object[] values) {
      var parts = new ArrayList<String>();
      for (var value : values) {
        var source = Show.source(value);
        if (source.isEmpty()) {
          return Optional.empty();
        }
        parts.add(source.get());
      }
      return Optional.of(".example(" + String.join(", ", parts) + ")");
    }

    private Object[] draw(Choices choices) {
      var source = new Source(choices);
      var values = new Object[spec.draws().size()];
      for (int i = 0; i < values.length; i++) {
        values[i] = source.draw(spec.draws().get(i));
      }
      return values;
    }

    private Attempt attempt(Choices choices) {
      return attempt(choices, null);
    }

    /**
     * A try, not run when its drawn choices are one of {@code skip}'s, typed as the corpus writes
     * them.
     */
    private Attempt attempt(Choices choices, java.util.@Nullable Set<String> skip) {
      Object[] values;
      try {
        values = draw(choices);
        if (skip != null
            && !skip.isEmpty()
            && skip.contains(Corpus.typed(choices.drawn(), choices.bounds()))) {
          return new Attempt(choices.drawn(), choices.bounds(), DUPLICATE, null);
        }
      } catch (Source.Rejected e) {
        return new Attempt(choices.drawn(), choices.bounds(), e.by, null);
      } catch (Choices.Overrun e) {
        return new Attempt(choices.drawn(), choices.bounds(), "the byte buffer", null);
      }
      try {
        spec.body().run(values);
        return new Attempt(choices.drawn(), choices.bounds(), null, null);
      } catch (Source.Rejected e) {
        return new Attempt(choices.drawn(), choices.bounds(), e.by, null);
      } catch (Choices.Overrun e) {
        return new Attempt(choices.drawn(), choices.bounds(), "the byte buffer", null);
      } catch (Throwable failure) {
        return aborted(failure)
            ? new Attempt(choices.drawn(), choices.bounds(), "assumeTrue()", null)
            : new Attempt(choices.drawn(), choices.bounds(), null, failure);
      }
    }
  }

  /** JUnit's and opentest4j's own assumptions discard a try too. */
  private static boolean aborted(Throwable failure) {
    var name = failure.getClass().getName();
    return name.equals("org.opentest4j.TestAbortedException")
        || name.equals("org.junit.AssumptionViolatedException");
  }
}
