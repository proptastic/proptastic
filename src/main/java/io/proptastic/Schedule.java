package io.proptastic;

import io.proptastic.core.Interleaving;
import io.proptastic.core.Plain;
import io.proptastic.core.Show;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * One schedule of steps on threads: each thread takes its steps on a state they share, but only one
 * runs at a time, and the others wait at a point proptastic sees. The points are before each step
 * after a thread's first, and before each {@link Proptastic#lock(String)} is taken. At each, {@link
 * Picker} says which thread goes on, so the same picks are the same run, every time.
 *
 * <p>A thread asking for a lock another holds waits, and another runs. A thread waiting for what
 * proptastic can only try again, a queue's element or a lock held through another of its views,
 * waits until another thread moves, then tries again; a parked one, until it's unparked. When none
 * can run and some haven't finished, they're deadlocked. A thread that doesn't come back to a point
 * in {@link #STUCK} is blocked in something proptastic doesn't schedule, or never ends.
 */
final class Schedule<S> {
  /** How long a running thread may go without reaching a point. */
  static final Duration STUCK = Duration.ofSeconds(10);

  /** {@link #STUCK}, or shorter in proptastic's own tests of a stuck thread. */
  static volatile Duration stuckAfter = STUCK;

  private static final ThreadLocal<Schedule<?>.@Nullable Worker> CURRENT = new ThreadLocal<>();

  private final Script<S> script;
  private final List<Script.Drawn> first;
  private final List<List<Script.Drawn>> threads;
  private final Pool pool = new Pool();
  private final List<io.proptastic.core.Step> firstTaken = new ArrayList<>();
  private final Picker picker;
  private final S state;
  private final Object monitor = new Object();
  private final Waits[] waits;
  private final List<Interleaving.Event> events = new ArrayList<>();
  private final List<Call> calls = new ArrayList<>();
  private final List<Thread> workers = new ArrayList<>();
  private int running = -1;
  private int clock;
  private long moves;

  /**
   * The moves that may have let a waiting thread go on: every move but a waiting thread's failed
   * try again, so two such threads never wake each other for ever.
   */
  private long changes;

  private boolean over;
  private String pausedAt = "";
  private @Nullable Ended ended;

  /** Says which of the threads able to run goes on, at each point. */
  interface Picker {
    /**
     * Which of {@code options} threads goes on, from 0; the first is the one that was running when
     * {@code preempts}, so any other is a preemption.
     */
    int pick(int options, boolean preempts);
  }

  /** Where each thread is: running or able to, waiting for a lock, or done. */
  private static final class Waits {
    @Nullable Object lock;
    @Nullable Object condition;

    /** The lock or monitor a thread waiting on a condition takes again once signalled. */
    @Nullable Object retakes;

    /** Whether its wait has a timeout: it wakes when no thread could run, as the time runs out. */
    boolean timed;

    /** What it waits for that proptastic can only try again: {@code an element of …}. */
    @Nullable String tries;

    /** The changes it has tried at: once there are more, it tries again. */
    long triedAt;

    /** Whether its timed wait ran out. */
    boolean expired;

    /** Whether it's parked, until it's unparked. */
    boolean parked;

    /** An unpark given while it wasn't parked, which its next park takes at once. */
    boolean permit;

    boolean done;
  }

  /** How a condition's lock is let go entirely, and taken again as many times as it was held. */
  record Reentry(java.util.function.IntConsumer letAll, java.util.function.IntConsumer takeAll) {}

  /** Who holds a lock or monitor, and how many times over. */
  private static final class Holding {
    final int thread;
    int count;

    Holding(int thread) {
      this.thread = thread;
    }
  }

  private final java.util.IdentityHashMap<Object, Holding> holdings =
      new java.util.IdentityHashMap<>();
  private final java.util.IdentityHashMap<Object, String> names = new java.util.IdentityHashMap<>();
  private final java.util.Map<String, Integer> counted = new java.util.HashMap<>();
  private final List<Object> met = new ArrayList<>();

  /**
   * {@code kind} named for a reader, the same in every run: a lock(…)'s quoted name as it is, else
   * {@code monitor of Counter #1}, numbered in the order this schedule first met it.
   */
  String named(Object key, String kind) {
    return names.computeIfAbsent(
        key,
        unnamed -> {
          met.add(unnamed);
          if (kind.startsWith("\"")) {
            return kind;
          }
          int seen = counted.merge(kind, 1, Integer::sum);
          // a field names its monitor well enough alone, until a second object is met there
          return kind.contains(".") && seen == 1 ? kind : kind + " #" + seen;
        });
  }

  /**
   * One step as a thread took it: which thread, which of its steps, when it started and returned on
   * the schedule's clock, and how it ended.
   */
  record Call(int thread, Script.Drawn drawn, int start, int end, Outcome outcome) {}

  /** How a schedule ended other than with every thread done: what to say, and the bug's key. */
  record Ended(String message, @Nullable String bug, @Nullable Throwable cause) {}

  /**
   * What a schedule did: its calls, its events, the state they left, or how it ended early; and how
   * many locks and monitors it named.
   */
  record Result<S>(
      List<Call> calls,
      List<Interleaving.Event> events,
      S state,
      @Nullable Ended ended,
      boolean overBudget,
      List<io.proptastic.core.Step> first,
      int locks) {}

  /**
   * How many points in the code under test one step may switch at (decision 74): past them, it runs
   * on without switching, so a loop over a field a million times isn't a million choices.
   */
  static final int POINT_BUDGET = 100;

  /** Whether a step passed its points' budget in this schedule. */
  private boolean overBudget;

  Schedule(Script<S> script, Threads.Run run, Picker picker) {
    this.script = script;
    this.first = run.first();
    this.threads = run.threads();
    this.picker = picker;
    this.state = script.start();
    this.waits = new Waits[threads.size()];
    for (int thread = 0; thread < waits.length; thread++) {
      waits[thread] = new Waits();
    }
  }

  /** The worker the calling thread is, when it runs steps on a schedule. */
  static Schedule<?>.@Nullable Worker current() {
    return CURRENT.get();
  }

  /** Runs the schedule to its end: the first steps, on this thread, then the threads'. */
  Result<S> run() throws InterruptedException {
    if (!takeFirst()) {
      return result();
    }
    for (int thread = 0; thread < threads.size(); thread++) {
      var worker = new Worker(thread);
      var started = new Thread(worker, "proptastic thread " + (thread + 1));
      started.setDaemon(true);
      workers.add(started);
    }
    synchronized (monitor) {
      workers.forEach(Thread::start);
      decide(-1);
      awaitEnd();
    }
    if (ended == null || !"stuck".equals(ended.bug())) {
      for (var worker : workers) {
        worker.join(stuckAfter.toMillis());
      }
    }
    return result();
  }

  private Result<S> result() {
    return new Result<>(
        List.copyOf(calls),
        List.copyOf(events),
        state,
        ended,
        overBudget,
        List.copyOf(firstTaken),
        met.size());
  }

  /**
   * The steps before the threads, one at a time on this thread, where no point switches, each
   * invariant checked after each, as on one thread: whether every one was taken without failing.
   */
  private boolean takeFirst() {
    for (int number = 1; number <= first.size(); number++) {
      var drawn = first.get(number - 1);
      try {
        var step = script.takeAlone(drawn, state, pool);
        if (step != null) {
          firstTaken.add(step);
          if (!firstHolds()) {
            return false;
          }
        }
      } catch (Throwable thrown) {
        firstFailed(drawn, thrown);
        return false;
      }
    }
    return true;
  }

  /** A first step failed: it's shown last, and the schedule ends with its failure. */
  private void firstFailed(Script.Drawn drawn, Throwable thrown) {
    if (Script.unwrapped(thrown)) {
      throw sneaky(thrown);
    }
    firstTaken.add(script.step(drawn));
    var line =
        Plain.format(
            "step %d of the first steps %s: %s",
            firstTaken.size(),
            thrown instanceof AssertionError ? "failed" : "threw",
            Show.anywhere().value(script.step(drawn)));
    ended = new Ended(line, null, thrown);
  }

  /** Whether every invariant holds after the first steps so far; else the schedule has ended. */
  private boolean firstHolds() {
    for (var invariant : script.invariants()) {
      if (!invariant.holds().holds(state)) {
        var line =
            Plain.format(
                "invariant %s broke after step %d of the first steps",
                Show.quoted(invariant.name()), firstTaken.size());
        ended = new Ended(line, "invariant " + invariant.name(), null);
        return false;
      }
    }
    return true;
  }

  @SuppressWarnings("unchecked") // rethrows what a step threw, unwrapped, as Script does
  private static <T extends Throwable> RuntimeException sneaky(Throwable thrown) throws T {
    throw (T) thrown;
  }

  /**
   * Holding the monitor: waits for the schedule to end, in tenths of {@link #stuckAfter}; ten in a
   * row with no thread reaching a point is a thread stuck. Counted, not timed by the clock, which
   * nothing that draws may read.
   */
  private void awaitEnd() throws InterruptedException {
    long seen = moves;
    int idle = 0;
    while (!over) {
      monitor.wait(Math.max(1, stuckAfter.toMillis() / 10));
      idle = moves == seen ? idle + 1 : 0;
      seen = moves;
      if (!over && idle >= 10) {
        end(new Ended(stuck(workers.get(running)), "stuck", null));
      }
    }
  }

  /** A thread of the schedule: takes its steps, waiting its turn at every point. */
  final class Worker implements Runnable {
    private final int thread;

    /** The points in the code under test this thread's step has passed so far. */
    private int pointsThisStep;

    Worker(int thread) {
      this.thread = thread;
    }

    @Override
    public void run() {
      CURRENT.set(this);
      try {
        takeAll();
      } catch (Abandoned abandoned) {
        // the schedule ended elsewhere: a deadlock, or another thread's failure
      } catch (RuntimeException | Error broken) {
        // proptastic's own, such as steps that ran differently on the same schedule
        synchronized (monitor) {
          end(new Ended(String.valueOf(broken.getMessage()), "error", broken));
        }
      } finally {
        CURRENT.remove();
      }
    }

    /** Its steps, in order, a point before each but the first; then it's done. */
    private void takeAll() {
      synchronized (monitor) {
        turn();
      }
      var steps = threads.get(thread);
      for (int number = 1; number <= steps.size(); number++) {
        if (number > 1) {
          point();
        }
        take(number, steps.get(number - 1));
      }
      synchronized (monitor) {
        waits[thread].done = true;
        decide(-1);
      }
    }

    private void take(int number, Script.Drawn drawn) {
      int start;
      pointsThisStep = 0;
      synchronized (monitor) {
        start = clock++;
        events.add(Interleaving.Event.started(thread, number, script.step(drawn)));
      }
      Outcome outcome;
      try {
        outcome = Outcome.take(script, drawn, state, pool);
      } catch (Abandoned abandoned) {
        throw abandoned;
      } catch (Throwable thrown) {
        failed(number, drawn, thrown);
        throw new Abandoned();
      }
      synchronized (monitor) {
        calls.add(new Call(thread, drawn, start, clock++, outcome));
        var shown = outcome.shown();
        if (!shown.isEmpty()) {
          events.add(Interleaving.Event.answered(thread, shown));
        }
      }
    }

    private void failed(int number, Script.Drawn drawn, Throwable thrown) {
      synchronized (monitor) {
        var line =
            Plain.format(
                "step %d of thread %d %s: %s",
                number,
                thread + 1,
                thrown instanceof AssertionError ? "failed" : "threw",
                Show.anywhere().value(script.step(drawn)));
        end(new Ended(line, null, thrown));
      }
    }

    /** A point: the picker says which thread goes on, perhaps this one. */
    void point() {
      point("");
    }

    /** Takes {@code lock}, waiting while another thread holds it. */
    void take(ScheduledLock lock) {
      acquire(lock, named(lock, lock.shown()), lock::takeNow);
    }

    /** Lets {@code lock} go: a thread waiting for it can run again. */
    void release(ScheduledLock lock) {
      let(lock, named(lock, lock.shown()), lock::releaseNow);
    }

    /**
     * A point in the code under test, before {@code where}: as {@link #point(String)}, until this
     * step has passed {@link #POINT_BUDGET} of them, and after that none.
     */
    void codePoint(String where) {
      if (++pointsThisStep > POINT_BUDGET) {
        if (pointsThisStep == POINT_BUDGET + 1) {
          synchronized (monitor) {
            overBudget = true;
          }
        }
        return;
      }
      point(where);
    }

    /** A point before {@code where}, which a preemption here names: {@code reads Counter.count}. */
    void point(String where) {
      synchronized (monitor) {
        pausedAt = where;
        decide(thread);
      }
    }

    /**
     * Takes {@code key}, a lock or a monitor named {@code shown}, waiting while another thread
     * holds it; then {@code take} takes it for real, which can't block, as no other thread runs.
     */
    void acquire(Object key, String shown, Runnable take) {
      acquireTrying(
          key,
          shown,
          () -> {
            take.run();
            return true;
          });
    }

    /**
     * Takes {@code key} as {@link #acquire} does, {@code take} trying it for real: when it can't,
     * as another thread holds it through another of its views, this one waits for another to move,
     * then tries again.
     */
    void acquireTrying(Object key, String shown, BooleanSupplier take) {
      point("takes " + shown);
      synchronized (monitor) {
        boolean again = false;
        while (true) {
          if (heldByAnother(key)) {
            waitFor(key, shown);
            again = false;
          } else if (take.getAsBoolean()) {
            break;
          } else {
            awaitChange(shown, false, again);
            again = true;
          }
        }
        held(key);
        events.add(Interleaving.Event.held(thread, "locks", shown));
      }
    }

    /**
     * Tries {@code key} once, as {@code tryLock} does: whether it's free and {@code take} took it.
     */
    boolean tryAcquire(Object key, String shown, BooleanSupplier take) {
      point("tries " + shown);
      synchronized (monitor) {
        if (heldByAnother(key) || !take.getAsBoolean()) {
          return false;
        }
        held(key);
        events.add(Interleaving.Event.held(thread, "locks", shown));
        return true;
      }
    }

    /** Holding the monitor: this thread holds {@code key} once more. */
    private void held(Object key) {
      holdings.computeIfAbsent(key, unheld -> new Holding(thread)).count++;
    }

    /** Holding the monitor: waits while another thread holds {@code key}. */
    private void waitFor(Object key, String shown) {
      events.add(Interleaving.Event.detail(thread, "waits for " + shown));
      waits[thread].lock = key;
      decide(-1);
    }

    /**
     * Tries {@code attempt} until it's done, as for {@code shown}, which proptastic can only try
     * again, such as a queue's element: between tries, waits for another thread to move. Whether it
     * was done, or, {@code timed}, the time ran out first, when no thread could run.
     */
    boolean until(String shown, boolean timed, BooleanSupplier attempt) {
      boolean again = false;
      while (!attempt.getAsBoolean()) {
        if (!awaitChange(shown, timed, again)) {
          return false;
        }
        again = true;
      }
      return true;
    }

    /**
     * Hands the turn on until another thread moves, which may let {@code shown} go on; {@code
     * again} when this thread tried and failed once more since it last waited, which is no move.
     * False when, {@code timed}, the time ran out.
     */
    private boolean awaitChange(String shown, boolean timed, boolean again) {
      synchronized (monitor) {
        var wait = waits[thread];
        if (!again) {
          events.add(Interleaving.Event.detail(thread, "waits for " + shown));
        }
        wait.tries = shown;
        wait.timed = timed;
        wait.expired = false;
        wait.triedAt = again ? changes : changes + 1;
        decide(-1, !again);
        wait.tries = null;
        wait.timed = false;
        return !wait.expired;
      }
    }

    /**
     * Parks, as {@code LockSupport.park} does: on at once with an unpark given since the last park,
     * else waiting for one, or, {@code timed}, until no thread could run.
     */
    void park(boolean timed) {
      synchronized (monitor) {
        var wait = waits[thread];
        if (wait.permit) {
          wait.permit = false;
          return;
        }
        events.add(Interleaving.Event.detail(thread, "parks"));
        wait.parked = true;
        wait.timed = timed;
        decide(-1);
        wait.parked = false;
        wait.timed = false;
      }
    }

    /** Unparks {@code target}, as {@code LockSupport.unpark} does: whether it's this schedule's. */
    boolean unpark(Thread target) {
      synchronized (monitor) {
        int unparked = workers.indexOf(target);
        if (unparked < 0) {
          return false;
        }
        var wait = waits[unparked];
        if (wait.parked) {
          wait.parked = false;
          wait.timed = false;
          events.add(Interleaving.Event.detail(thread, "unparks thread " + (unparked + 1)));
        } else {
          wait.permit = true;
        }
        return true;
      }
    }

    /** Lets {@code key} go, once: when it's free, a thread waiting for it can run again. */
    void let(Object key, String shown, Runnable let) {
      synchronized (monitor) {
        var held = holdings.get(key);
        if (over && (held == null || held.thread != thread)) {
          // an abandoned thread unwinding, its lock let go while it waited: nothing to let go
          return;
        }
        let.run();
        var holding = holdings.get(key);
        if (holding != null && --holding.count == 0) {
          holdings.remove(key);
          for (var wait : waits) {
            if (same(wait.lock, key)) {
              wait.lock = null;
            }
          }
        }
        if (!over) {
          events.add(Interleaving.Event.held(thread, "unlocks", shown));
        }
      }
    }

    /**
     * Waits on {@code condition} of {@code key}: lets the lock go entirely, as await does, waits
     * for a signal, then takes it again as many times as it held it.
     */
    void await(Object condition, Object key, String shown, Reentry reentry) {
      int held;
      synchronized (monitor) {
        var holding = holdings.remove(key);
        held = holding == null ? 0 : holding.count;
        reentry.letAll().accept(held);
        freed(key);
        events.add(Interleaving.Event.detail(thread, "awaits a signal on " + shown));
        waits[thread].condition = condition;
        waits[thread].retakes = key;
        decide(-1);
        while (heldByAnother(key)) {
          events.add(Interleaving.Event.detail(thread, "waits for " + shown));
          waits[thread].lock = key;
          decide(-1);
        }
        holdings.computeIfAbsent(key, unheld -> new Holding(thread)).count = held;
        waits[thread].retakes = null;
        reentry.takeAll().accept(held);
        events.add(Interleaving.Event.detail(thread, "locks " + shown + " again"));
      }
    }

    /** Signals {@code condition}: the first waiting thread, or all, can go on once it's free. */
    void signal(Object condition, boolean all) {
      synchronized (monitor) {
        for (var wait : waits) {
          if (same(wait.condition, condition)) {
            woken(wait);
            if (!all) {
              break;
            }
          }
        }
      }
    }

    /**
     * Before {@code monitor.wait()} on {@code key}: lets it go in the schedule and hands the turn
     * on, without blocking, as the caller then waits on the monitor for real, which lets it go for
     * real. Returns how many times it was held, for {@link #retake}.
     */
    int letForWait(Object key, String shown, boolean timed) {
      synchronized (monitor) {
        var holding = holdings.remove(key);
        freed(key);
        events.add(Interleaving.Event.detail(thread, "waits on " + shown));
        waits[thread].condition = key;
        waits[thread].retakes = key;
        waits[thread].timed = timed;
        handOff();
        return holding == null ? 0 : holding.count;
      }
    }

    /** Whether this thread, waiting on a monitor, has been signalled and given the turn. */
    boolean waited() {
      synchronized (monitor) {
        if (over) {
          throw new Abandoned();
        }
        return running == thread && waits[thread].condition == null && waits[thread].lock == null;
      }
    }

    /** After a monitor's wait: holds {@code key} again, as many times as before. */
    void retake(Object key, String shown, int held) {
      synchronized (monitor) {
        holdings.computeIfAbsent(key, unheld -> new Holding(thread)).count = held;
        waits[thread].retakes = null;
        events.add(Interleaving.Event.detail(thread, "locks " + shown + " again"));
      }
    }

    /** {@code key}'s name in this schedule: see {@link Schedule#named}. */
    String named(Object key, String kind) {
      synchronized (monitor) {
        return Schedule.this.named(key, kind);
      }
    }

    /**
     * A waiter signalled: it waits no more for the signal, but for its lock or monitor while
     * another thread holds it, so it's never given the turn before it can take it.
     */
    private void woken(Waits wait) {
      wait.condition = null;
      wait.timed = false;
      var key = wait.retakes;
      if (key != null && holdings.containsKey(key)) {
        wait.lock = key;
      }
    }

    /** {@code key} is free: the threads waiting for it can run again. */
    private void freed(Object key) {
      for (var wait : waits) {
        if (same(wait.lock, key)) {
          wait.lock = null;
        }
      }
    }

    private boolean heldByAnother(Object key) {
      var holding = holdings.get(key);
      return holding != null && holding.thread != thread;
    }

    /** Waits, holding the monitor, until it's this thread's turn. */
    private void turn() {
      while (running != thread && !over) {
        try {
          monitor.wait();
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          throw new Abandoned();
        }
      }
      if (over) {
        throw new Abandoned();
      }
    }
  }

  /**
   * Holding the monitor: picks the thread to go on, {@code from} the running one when it could go
   * on too, and waits for this thread's turn unless it's done. No thread able to go on, some not
   * done, is a deadlock.
   */
  private void decide(int from) {
    decide(from, true);
  }

  /** As {@link #decide(int)}; {@code changes} unless it's a waiting thread's failed try again. */
  private void decide(int from, boolean changes) {
    if (over) {
      throw new Abandoned();
    }
    moves++;
    if (changes) {
      this.changes++;
    }
    var options = optionsOrTimeout(from);
    var worker = current();
    if (options.isEmpty()) {
      end(allDone() ? null : new Ended(deadlock(), "deadlock", null));
    } else {
      running = options.get(picker.pick(options.size(), from >= 0));
      if (from >= 0 && running != from && !pausedAt.isEmpty()) {
        events.add(Interleaving.Event.detail(from, "paused before it " + pausedAt));
      }
      pausedAt = "";
      monitor.notifyAll();
    }
    if (worker != null && !waits[worker.thread].done) {
      worker.turn();
    }
  }

  /**
   * Holding the monitor: picks the thread to go on as {@link #decide} does, for one that leaves the
   * turn without waiting for it here, as a thread about to wait on a monitor for real does.
   */
  private void handOff() {
    if (over) {
      throw new Abandoned();
    }
    moves++;
    changes++;
    var options = optionsOrTimeout(-1);
    if (options.isEmpty()) {
      end(allDone() ? null : new Ended(deadlock(), "deadlock", null));
    } else {
      running = options.get(picker.pick(options.size(), false));
      pausedAt = "";
    }
    monitor.notifyAll();
  }

  /** The threads that could go on, after a timed wait times out if none could. */
  private List<Integer> optionsOrTimeout(int from) {
    var options = options(from);
    return options.isEmpty() && timedOut() ? options(from) : options;
  }

  /**
   * When no thread can go on: the first waiting with a timeout times out, as its time would run out
   * with no other thread to wake it; whether one did.
   */
  private boolean timedOut() {
    for (int thread = 0; thread < waits.length; thread++) {
      var wait = waits[thread];
      if (wait.timed && (wait.condition != null || wait.tries != null || wait.parked)) {
        wait.condition = null;
        wait.timed = false;
        wait.expired = wait.tries != null;
        wait.tries = null;
        wait.parked = false;
        events.add(Interleaving.Event.detail(thread, "times out waiting"));
        return true;
      }
    }
    return false;
  }

  /** The threads that could go on: {@code from} first, when it's running and could. */
  private List<Integer> options(int from) {
    var options = new ArrayList<Integer>();
    if (from >= 0) {
      options.add(from);
    }
    for (int thread = 0; thread < waits.length; thread++) {
      if (thread != from
          && !waits[thread].done
          && waits[thread].lock == null
          && waits[thread].condition == null
          && !waits[thread].parked
          && !waitsForNoChange(thread)
          && !mustRetake(thread)) {
        options.add(thread);
      }
    }
    return options;
  }

  /** Whether {@code thread} waits to try again, and no thread has moved since it last tried. */
  private boolean waitsForNoChange(int thread) {
    var wait = waits[thread];
    return wait.tries != null && wait.triedAt >= changes;
  }

  /**
   * Whether {@code thread}, signalled after a wait, can't yet take back the lock or monitor it
   * waited on, as another thread holds it: given the turn, it couldn't go on.
   */
  private boolean mustRetake(int thread) {
    var key = waits[thread].retakes;
    if (key == null) {
      return false;
    }
    var holding = holdings.get(key);
    return holding != null && holding.thread != thread;
  }

  // a lock or a monitor is itself, not whatever equals it
  @SuppressWarnings("ReferenceEquality")
  private static boolean same(@Nullable Object held, Object key) {
    return held == key;
  }

  private boolean allDone() {
    for (var wait : waits) {
      if (!wait.done) {
        return false;
      }
    }
    return true;
  }

  /** Holding the monitor: the schedule is over, {@code why} if not every thread finished. */
  private void end(@Nullable Ended why) {
    if (!over) {
      ended = why;
      over = true;
      monitor.notifyAll();
    }
  }

  /**
   * {@code deadlock: thread 1 holds "London", waits for "NewYork"; thread 2 holds "NewYork", waits
   * for "London"}.
   */
  private String deadlock() {
    var stuck = new ArrayList<String>();
    for (int thread = 0; thread < waits.length; thread++) {
      var lock = waits[thread].lock;
      if (lock != null) {
        stuck.add(
            Plain.format(
                "thread %d holds %s, waits for %s",
                thread + 1, held(thread), names.getOrDefault(lock, "a lock")));
      } else if (waits[thread].condition != null) {
        stuck.add(
            Plain.format(
                "thread %d holds %s, awaits a signal no thread will give",
                thread + 1, held(thread)));
      } else if (waits[thread].tries != null) {
        stuck.add(holding(thread) + "waits for " + waits[thread].tries);
      } else if (waits[thread].parked) {
        stuck.add(holding(thread) + "parks, and no thread will unpark it");
      }
    }
    return "deadlock: " + String.join("; ", stuck);
  }

  /**
   * {@code thread 1 } and what it holds that proptastic tracks, if anything: a lock it only tries,
   * such as a {@code StampedLock}'s, isn't tracked, so it's never said to hold nothing.
   */
  private String holding(int thread) {
    var held = held(thread);
    return Plain.format("thread %d ", thread + 1)
        + (held.equals("nothing") ? "" : Plain.format("holds %s, ", held));
  }

  private String held(int thread) {
    var named =
        met.stream()
            .filter(key -> holdings.containsKey(key) && holdings.get(key).thread == thread)
            .map(key -> names.getOrDefault(key, "a lock"))
            .collect(Collectors.joining(" and "));
    return named.isEmpty() ? "nothing" : named;
  }

  /** {@code 10 seconds}, or {@code 300 ms} under a second. */
  private static String shown(Duration wait) {
    return wait.toMillis() % 1000 == 0 ? wait.toSeconds() + " seconds" : wait.toMillis() + " ms";
  }

  /** A thread blocked for real in {@code call}, which proptastic doesn't schedule, said so. */
  private static String blockedIn(Thread worker, String call) {
    return Plain.format(
        ("%s is blocked in %s, which proptastic doesn't schedule: it runs one thread at a time,"
            + " so the thread that would let this one go on can't run. That's proptastic's"
            + " limit, not a deadlock it found in the code: schedule it with what proptastic"
            + " does (synchronized, a Lock, a Condition, a blocking queue's put and take, a"
            + " StampedLock, LockSupport.park), or take its locks from lock(…)."),
        worker.getName().replace("proptastic ", ""),
        call);
  }

  private String stuck(Thread worker) {
    var trace = worker.getStackTrace();
    var frames =
        java.util.Arrays.stream(trace)
            .limit(8)
            .map(frame -> "\n  at " + frame)
            .collect(Collectors.joining());
    var blocked = Blocked.in(worker.getState(), trace);
    if (blocked.isPresent()) {
      return blockedIn(worker, blocked.get()) + frames;
    }
    return Plain.format(
        ("%s didn't come back to proptastic in %s: it's waiting on something"
            + " proptastic doesn't schedule (synchronized, a sleep, another thread), or it never"
            + " ends. Take its locks from lock(…).%s"),
        worker.getName().replace("proptastic ", ""),
        shown(stuckAfter),
        frames);
  }
}
