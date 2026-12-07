package io.proptastic;

import io.proptastic.core.HowSure;
import io.proptastic.core.NotAllowed;
import io.proptastic.core.Plain;
import io.proptastic.core.Setting;
import io.proptastic.core.Step;
import io.proptastic.core.Trace;
import io.proptastic.tla.Followed;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * One property's runs following a spec that has no graph, by TLC traces. Each run's steps are kept
 * as it goes; once the runs are done, each distinct step goes to TLC, in one job, at the constants
 * the spec's config sets. If TLC doesn't allow one, the runs are run again, each step judged as
 * it's taken from what TLC said, so the first run that took it fails there and shrinks as any
 * failure does. A step a shrink reaches that TLC hasn't judged goes to TLC when its run ends, with
 * the run's other new steps. A state whose values are past TLC's 32-bit integers left the model, as
 * a state outside the constants does: counted, and the rest of that run isn't checked.
 *
 * <p>TLC judges a step from the whole state, so the state must give every variable the spec
 * declares. It says nothing of behaviours no run reached, and checks the config's invariants only
 * on the state a failure reached.
 *
 * @param <S> the state the steps are taken on
 */
final class SpecTraces<S> implements Spec.Route<S>, Runner.Later {
  private static final Pattern WHOLE = Pattern.compile("-?\\d+");

  private final Spec<S> spec;
  private final SpecActions actions;
  private final List<String> variables;
  private final TlcTraces traces;
  private final TracedStep failure;
  private final TracedSteps steps = new TracedSteps();

  /** The steps a run took, judging, that TLC hasn't judged yet: judged when the run ends. */
  private final List<Taken> pending = new ArrayList<>();

  private boolean judging;
  private int runs;
  private long left;
  private boolean out;
  private int at;

  /** A step a run took, and what its failure names: the steps up to it and the state it left. */
  private record Taken(TracedSteps.Step step, List<Step> through, Optional<String> state) {}

  SpecTraces(Spec<S> spec, SpecConfig files, Map<String, String> unreachable) {
    this.spec = spec;
    var followed = Followed.of(files.module(), files.config());
    var declared = new LinkedHashSet<>(files.variables());
    declared.remove("last");
    this.variables = List.copyOf(declared);
    this.actions = new SpecActions(spec.name(), followed.actions(), unreachable);
    this.traces = new TlcTraces(files, followed, variables);
    this.failure = new TracedStep(files, followed, variables);
  }

  @Override
  public void start(S state) {
    runs += Determinism.one();
    pending.clear();
    var projected = given(state);
    out = !spec.within(state) || beyond(projected);
    if (out) {
      return;
    }
    at = steps.state(projected);
    var first = TracedSteps.Step.start(at);
    steps.took(first);
    if (judging) {
      judged(new Taken(first, List.of(), Optional.empty()));
    }
  }

  @Override
  public void step(S state, List<Step> taken) {
    var step = taken.get(taken.size() - 1);
    if (out || !spec.within(state)) {
      out = true;
      left += Determinism.one();
      return;
    }
    var projected = given(state);
    var last = Spec.lastOf(step);
    if (beyond(projected) || beyond(last)) {
      out = true;
      left += Determinism.one();
      return;
    }
    var edge = new TracedSteps.Step(at, steps.last(last), steps.state(projected));
    steps.took(edge);
    at = edge.after();
    if (judging) {
      judged(new Taken(edge, taken, Trace.stateOf(state)));
    }
  }

  /** Judging: fails at a step TLC didn't allow; one TLC hasn't judged waits for the run's end. */
  private void judged(Taken taken) {
    var verdict = steps.verdict(taken.step());
    if (verdict.isEmpty()) {
      pending.add(taken);
    } else if (verdict.get() == TracedSteps.Verdict.NOT_ALLOWED) {
      end(); // a step before it TLC hasn't judged fails first, if it's one TLC doesn't allow
      fail(taken);
    }
  }

  /** The run ended: the steps it took that TLC hasn't judged go to TLC, failing at the first. */
  @Override
  public void end() {
    var jar = Setting.TLC.value();
    if (pending.isEmpty() || jar == null) {
      return;
    }
    var judged = pending.stream().map(Taken::step).distinct().toList();
    steps.judged(traces.judged(jar, steps, judged));
    for (var taken : List.copyOf(pending)) {
      if (steps.verdict(taken.step()).orElseThrow() == TracedSteps.Verdict.NOT_ALLOWED) {
        pending.clear();
        fail(taken);
      }
    }
    pending.clear();
  }

  /**
   * Every step the runs took goes to TLC, each distinct one once: whether it allowed them all. If
   * not, from now on each step is judged as it's taken.
   */
  @Override
  public boolean failed() {
    var jar = Setting.TLC.value();
    if (jar == null) {
      return false;
    }
    var unjudged = steps.unjudged();
    if (!unjudged.isEmpty()) {
      steps.judged(traces.judged(jar, steps, unjudged));
    }
    judging = steps.anyNotAllowed();
    return judging;
  }

  /** Fails at a step TLC didn't allow: a first state as the graph's does, a step as one. */
  private void fail(Taken taken) {
    var step = taken.step();
    var before = steps.state(step.before());
    if (step.first()) {
      throw spec.startsElsewhere(before);
    }
    var last = steps.last(step.last());
    var did = steps.state(step.after());
    throw new NotAllowed(
        spec.name(),
        spec.named() + " (TLA+)",
        () -> detail(before, last, did),
        new Trace(taken.through(), taken.state(), false));
  }

  /**
   * What the spec allowed, what the code did, what differs, and the invariants the code's state
   * keeps: one more TLC run, made only as the failure that's shown is read.
   */
  private String detail(
      Map<String, @Nullable Object> before,
      List<@Nullable Object> last,
      Map<String, @Nullable Object> did) {
    var said = failure.of(before, last, did);
    var allowed = said.allowed();
    var lines =
        allowed == null
            ? "  did     " + Spec.variables(did)
            : Spec.detail(allowed, List.of(before), did);
    return lines
        + said.invariants().stream().map(line -> "\n" + line).collect(Collectors.joining());
  }

  /** The state's projection, refused unless it gives every spec variable and only those. */
  private Map<String, @Nullable Object> given(S state) {
    var projected = spec.projected(state);
    for (var variable : variables) {
      if (!projected.containsKey(variable)) {
        throw new IllegalArgumentException(
            refused("the state doesn't give its variable " + variable));
      }
    }
    for (var key : projected.keySet()) {
      if (!variables.contains(key)) {
        throw new IllegalArgumentException(refused(key + " isn't one of its variables"));
      }
    }
    return projected;
  }

  private String refused(String why) {
    return Plain.format(
        "spec %s has no graph, so TLC judges each step from the whole state, and %s",
        spec.name(), why);
  }

  /** Whether a number in {@code value}, or a key of digits, is past TLC's 32-bit integers. */
  private static boolean beyond(@Nullable Object value) {
    if (value instanceof Long || value instanceof Integer) {
      long number = ((Number) value).longValue();
      return number < Integer.MIN_VALUE || number > Integer.MAX_VALUE;
    }
    if (value instanceof Map<?, ?> map) {
      return map.keySet().stream().anyMatch(SpecTraces::beyondKey)
          || map.values().stream().anyMatch(SpecTraces::beyond);
    }
    if (value instanceof Collection<?> items) {
      return items.stream().anyMatch(SpecTraces::beyond);
    }
    return false;
  }

  /** A key of digits is written to TLC as a number. */
  private static boolean beyondKey(@Nullable Object key) {
    var text = String.valueOf(key);
    if (!WHOLE.matcher(text).matches()) {
      return false;
    }
    try {
      return beyond(Long.parseLong(text));
    } catch (NumberFormatException tooLong) {
      return true;
    }
  }

  @Override
  public Runner.Later later() {
    return this;
  }

  @Override
  public void floor(Runner.Again again) {
    actions.floor(steps.byAction(), runs, again);
  }

  @Override
  public Map<String, Object> model() {
    return Following.model(spec.name(), spec.version(), "TLA+", List.of());
  }

  @Override
  public List<Map<String, Object>> outcomes() {
    return actions.outcomes(steps.byAction());
  }

  /**
   * {@code followed spec Reserve sha256:1a2b3c4d on 100 runs (TLC traces: 5,000 steps, 4,302
   * distinct) · actions Reserve 412 · … · left the model 0%}, the warnings, then how sure it is.
   */
  @Override
  public String claim(int passed) {
    var taken = steps.byAction();
    long share =
        SpecActions.share(left, taken.values().stream().mapToLong(Long::longValue).sum() + left);
    var unchecked =
        Setting.TLC.value() == null
            ? "\n! the steps weren't checked: set " + Setting.TLC.env() + " to TLC's tla2tools.jar"
            : "";
    return Plain.format(
            "followed %s on %,d runs (TLC traces: %,d steps, %,d distinct) · actions %s · left the model %d%%",
            spec.named(), runs, steps.steps(), steps.distinct(), actions.counted(taken), share)
        + HowSure.told(passed, HowSure.Unit.RUNS)
        + SpecActions.warned(share)
        + unchecked;
  }
}
