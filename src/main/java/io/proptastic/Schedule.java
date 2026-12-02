package io.proptastic;

import io.proptastic.core.Interleaving;
import io.proptastic.core.Show;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * One schedule of steps on threads: each thread takes its steps on a state they share, but only one
 * runs at a time, and the others wait at a point proptastic sees. The points are before each step
 * after a thread's first, and before each {@link Proptastic#lock(String)} is taken. At each, {@link
 * Picker} says which thread goes on, so the same picks are the same run, every time.
 *
 * <p>A thread asking for a lock another holds waits, and another runs. When none can run and some
 * haven't finished, they're deadlocked. A thread that doesn't come back to a point in {@link
 * #STUCK} is waiting on something proptastic doesn't schedule, or never ends.
 */
final class Schedule<S> {
  /** How long a running thread may go without reaching a point. */
  static final Duration STUCK = Duration.ofSeconds(10);

  /** {@link #STUCK}, or shorter in proptastic's own tests of a stuck thread. */
  static volatile Duration stuckAfter = STUCK;

  private static final ThreadLocal<Schedule<?>.@Nullable Worker> CURRENT = new ThreadLocal<>();

  private final Script<S> script;
  private final List<List<Script.Drawn>> threads;
  private final Picker picker;
  private final S state;
  private final Object monitor = new Object();
  private final Waits[] waits;
  private final List<Interleaving.Event> events = new ArrayList<>();
  private final List<Call> calls = new ArrayList<>();
  private final Set<ScheduledLock> locks = new LinkedHashSet<>();
  private final List<Thread> workers = new ArrayList<>();
  private int running = -1;
  private int clock;
  private long moves;
  private boolean over;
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
    @Nullable ScheduledLock lock;
    boolean done;
  }

  /**
   * One step as a thread took it: which thread, which of its steps, when it started and returned on
   * the schedule's clock, and how it ended.
   */
  record Call(int thread, Script.Drawn drawn, int start, int end, Outcome outcome) {}

  /** How a schedule ended other than with every thread done: what to say, and the bug's key. */
  record Ended(String message, @Nullable String bug, @Nullable Throwable cause) {}

  /** What a schedule did: its calls, its events, the state they left, or how it ended early. */
  record Result<S>(
      List<Call> calls, List<Interleaving.Event> events, S state, @Nullable Ended ended) {}

  Schedule(Script<S> script, List<List<Script.Drawn>> threads, Picker picker) {
    this.script = script;
    this.threads = threads;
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

  /** Runs the schedule to its end. */
  Result<S> run() throws InterruptedException {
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
    return new Result<>(List.copyOf(calls), List.copyOf(events), state, ended);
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
      synchronized (monitor) {
        start = clock++;
        events.add(Interleaving.Event.started(thread, number, script.step(drawn)));
      }
      Outcome outcome;
      try {
        outcome = Outcome.take(script, drawn, state);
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
            "step %d of thread %d %s: %s"
                .formatted(
                    number,
                    thread + 1,
                    thrown instanceof AssertionError ? "failed" : "threw",
                    Show.anywhere().value(script.step(drawn)));
        end(new Ended(line, null, thrown));
      }
    }

    /** A point: the picker says which thread goes on, perhaps this one. */
    void point() {
      synchronized (monitor) {
        decide(thread);
      }
    }

    /** Takes {@code lock}, waiting while another thread holds it. */
    void take(ScheduledLock lock) {
      point();
      synchronized (monitor) {
        locks.add(lock);
        while (lock.isLocked() && !lock.isHeldByCurrentThread()) {
          events.add(Interleaving.Event.detail(thread, "waits for " + lock.shown()));
          waits[thread].lock = lock;
          decide(-1);
        }
        lock.takeNow();
        events.add(Interleaving.Event.detail(thread, "locks " + lock.shown()));
      }
    }

    /** Lets {@code lock} go: a thread waiting for it can run again. */
    void release(ScheduledLock lock) {
      synchronized (monitor) {
        lock.releaseNow();
        if (over) {
          // let go as an abandoned thread unwinds: not part of the schedule
          return;
        }
        events.add(Interleaving.Event.detail(thread, "unlocks " + lock.shown()));
        if (!lock.isLocked()) {
          for (var wait : waits) {
            if (wait.lock == lock) {
              wait.lock = null;
            }
          }
        }
      }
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
    if (over) {
      throw new Abandoned();
    }
    moves++;
    var options = options(from);
    var worker = current();
    if (options.isEmpty()) {
      end(allDone() ? null : new Ended(deadlock(), "deadlock", null));
    } else {
      running = options.get(picker.pick(options.size(), from >= 0));
      monitor.notifyAll();
    }
    if (worker != null && !waits[worker.thread].done) {
      worker.turn();
    }
  }

  /** The threads that could go on: {@code from} first, when it's running and could. */
  private List<Integer> options(int from) {
    var options = new ArrayList<Integer>();
    if (from >= 0) {
      options.add(from);
    }
    for (int thread = 0; thread < waits.length; thread++) {
      if (thread != from && !waits[thread].done && waits[thread].lock == null) {
        options.add(thread);
      }
    }
    return options;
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
            "thread %d holds %s, waits for %s".formatted(thread + 1, held(thread), lock.shown()));
      }
    }
    return "deadlock: " + String.join("; ", stuck);
  }

  private String held(int thread) {
    var named =
        locks.stream()
            .filter(lock -> workers.get(thread).equals(lock.owner()))
            .map(ScheduledLock::shown)
            .collect(Collectors.joining(" and "));
    return named.isEmpty() ? "nothing" : named;
  }

  /** {@code 10 seconds}, or {@code 300 ms} under a second. */
  private static String shown(Duration wait) {
    return wait.toMillis() % 1000 == 0 ? wait.toSeconds() + " seconds" : wait.toMillis() + " ms";
  }

  private String stuck(Thread worker) {
    var frames =
        java.util.Arrays.stream(worker.getStackTrace())
            .limit(8)
            .map(frame -> "\n  at " + frame)
            .collect(Collectors.joining());
    return ("%s didn't come back to proptastic in %s: it's waiting on something"
            + " proptastic doesn't schedule (synchronized, a sleep, another thread), or it never"
            + " ends. Take its locks from lock(…).%s")
        .formatted(worker.getName().replace("proptastic ", ""), shown(stuckAfter), frames);
  }
}
