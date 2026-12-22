package io.proptastic.commands;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * The workers' shares of a guided search, each on a thread of its own, its properties searched in
 * {@link Turns}, and what they all found so far: with {@code --for} or {@code --tries} the others
 * go on past a property's find, and without an end the first find stops every search. Each slot
 * draws its searches' seeds from a stream of the plan's seed of its own (decision 169).
 */
final class Slots {
  /**
   * {@code <millis>} to a worker that takes no count when a count alone ends the search, about 50
   * days, as it reads 0 as no time at all (decision 169).
   */
  static final long OLDER_UNTIMED = 4_294_967_295L;

  /** What a worker says before why, of a property that failed before its search. */
  private static final String BEFORE = " failed before its search";

  /** One property to search: its manifest id, its test, its name, and which group's worker. */
  private record Job(String id, String test, String name, int group) {}

  private final Fuzz.Plan plan;
  private final Guided.Ready ready;
  private final List<Job> jobs;
  private final Live.Now[] now;

  /** Each slot's stream of seeds, which only that slot's thread draws from. */
  private final SplittableRandom[] seeds;

  private final Searched searched = new Searched();

  /** Something was found, and the others don't go on past it: every search stops. */
  private final AtomicBoolean stop = new AtomicBoolean();

  /** The person stopped it, as the build tool interrupted the task. */
  private final AtomicBoolean stopped = new AtomicBoolean();

  Slots(Fuzz.Plan plan, Guided.Ready ready, int workers) {
    this.plan = plan;
    this.ready = ready;
    this.jobs = jobs(plan, ready.groups);
    this.now = new Live.Now[workers];
    Arrays.fill(now, Live.Now.NONE);
    this.seeds = new SplittableRandom[workers];
    Arrays.setAll(seeds, slot -> Split.stream(plan.seed(), slot));
    searched.valid = Optional.of(0L);
    searched.reached = Optional.of(0L);
    searched.loaded = Optional.of(0L);
    searched.ran = ready.groups.get(0).shown();
  }

  private static List<Job> jobs(Fuzz.Plan plan, List<Guided.Group> groups) {
    var jobs = new ArrayList<Job>();
    for (var each : plan.chosen()) {
      var property = each.property();
      int group = 0;
      for (int at = 0; at < groups.size(); at++) {
        if (Guided.sameGroup(groups.get(at), each.module(), property.task())) {
          group = at;
          break;
        }
      }
      var test = property.className() + "#" + property.method();
      jobs.add(new Job(property.id(), test, Module.header(property), group));
    }
    return jobs;
  }

  /** Runs every slot, showing how it goes, until each is done; what they searched. */
  Searched search(Live live) {
    var threads = new ArrayList<Thread>();
    for (int slot = 0; slot < now.length; slot++) {
      var mine = new ArrayList<Job>();
      for (int at = slot; at < jobs.size(); at += now.length) {
        mine.add(jobs.get(at));
      }
      var first = slot == 0 ? ready.first : null;
      int index = slot;
      var thread = new Thread(() -> runSlot(index, mine, first), "proptastic-fuzz-slot-" + slot);
      thread.start();
      threads.add(thread);
    }
    waitFor(threads, live);
    synchronized (this) {
      var result = searched.copy();
      result.elapsed = live.elapsed();
      result.stopped = stopped.get();
      return result;
    }
  }

  /** Waits for every thread, an interruption on the way taken as the person stopping it. */
  private void waitFor(List<Thread> threads, Live live) {
    while (threads.stream().anyMatch(Thread::isAlive)) {
      live.show(totals());
      try {
        Thread.sleep(200);
      } catch (InterruptedException e) {
        stopped.set(true);
      }
    }
  }

  private boolean stopping() {
    return stop.get() || stopped.get();
  }

  /** The search so far, with each worker's search now, for the live line. */
  private synchronized Live.Now totals() {
    long tries = searched.tries;
    long kept = searched.kept;
    var reached = searched.reached.map(count -> new long[] {count, searched.loaded.orElse(0L)});
    var searching = new ArrayList<String>();
    for (var each : now) {
      tries += each.tries();
      kept += each.kept();
      if (each.branches().isPresent()
          && (reached.isEmpty() || each.branches().get()[0] > reached.get()[0])) {
        reached = each.branches();
      }
      if (!each.searching().isEmpty()) {
        searching.add(each.searching());
      }
    }
    return new Live.Now(tries, reached, kept, String.join(", ", searching));
  }

  /** One slot's properties, searched in turn. */
  private void runSlot(int slot, List<Job> mine, @Nullable Worker first) {
    var running = new AtomicReference<@Nullable Worker>(first);
    Turns.turns(
        mine,
        Turns.Time.of(plan),
        this::stopping,
        (job, share) -> {
          var worker = workerFor(running.get(), job);
          running.set(worker);
          if (worker == null) {
            return Turns.Went.OVER;
          }
          long millis = share.map(time -> Math.max(time.toMillis(), 1_000)).orElse(0L);
          var went = searchedOne(worker, job, slot, millis);
          if (went.isEmpty()) {
            running.set(null);
          }
          return went.orElse(Turns.Went.OVER);
        });
    halted(running.get());
  }

  private static void halted(@Nullable Worker worker) {
    if (worker != null) {
      worker.halt();
    }
  }

  /** The worker that runs {@code job}: the one running, if it's of its group, else a new one. */
  private @Nullable Worker workerFor(@Nullable Worker worker, Job job) {
    if (worker != null && worker.group == job.group()) {
      return worker;
    }
    halted(worker);
    try {
      return Worker.start(ready.groups.get(job.group()), job.group());
    } catch (Guided.NotReady notReady) {
      note(job.name() + " wasn't searched: " + notReady.why());
      return null;
    }
  }

  private synchronized void note(String said) {
    searched.notes.add(said);
  }

  /** One {@code FUZZ}, read to its end: how it went; none when the worker is no longer there. */
  private Optional<Turns.Went> searchedOne(Worker worker, Job job, int slot, long millis) {
    if (!worker.send(fuzz(worker, job, slot, millis))) {
      return ended(worker, job);
    }
    setNow(slot, Live.Now.searching(job.name()));
    boolean stopSent = false;
    while (true) {
      var line = worker.next(Duration.ofMillis(250));
      if (line.isPresent()) {
        var went = answered(line.get().split("\t", -1), job, slot);
        if (went.isPresent()) {
          setNow(slot, Live.Now.NONE);
          return went;
        }
        stopSent = stopSent || stoppedAtCount(worker, slot);
      } else if (worker.ended()) {
        setNow(slot, Live.Now.NONE);
        return ended(worker, job);
      } else {
        stopSent = stopSent || (stopping() && worker.send("STOP"));
      }
    }
  }

  /**
   * {@code FUZZ} for {@code job}, its seed the slot's next draw: with the count to a worker that
   * takes it, else a time it reads, and {@code STOP} once a {@code PROGRESS} passes the count.
   */
  private String[] fuzz(Worker worker, Job job, int slot, long millis) {
    var seed = Split.hex(seeds[slot].nextLong());
    if (plan.tries().isPresent() && worker.takesTries()) {
      var tries = Long.toUnsignedString(plan.tries().get());
      return new String[] {"FUZZ", job.id(), job.test(), seed, Long.toString(millis), tries};
    }
    var time = millis == 0 ? OLDER_UNTIMED : millis;
    return new String[] {"FUZZ", job.id(), job.test(), seed, Long.toString(time)};
  }

  /** {@code STOP} to a worker that takes no count once its search passes it: whether it went. */
  private boolean stoppedAtCount(Worker worker, int slot) {
    return !worker.takesTries() && pastTries(slot) && worker.send("STOP");
  }

  private synchronized boolean pastTries(int slot) {
    return plan.tries().filter(limit -> now[slot].tries() >= limit).isPresent();
  }

  private synchronized void setNow(int slot, Live.Now said) {
    now[slot] = said;
  }

  /** What one line of the worker's says of the search: none while it goes on, else how it went. */
  private synchronized Optional<Turns.Went> answered(String[] fields, Job job, int slot) {
    switch (fields[0]) {
      case "PROGRESS" -> {
        var branches = new long[] {number(fields, 5), number(fields, 6)};
        now[slot] =
            new Live.Now(number(fields, 1), Optional.of(branches), number(fields, 3), job.name());
        return Optional.empty();
      }
      case "FOUND" -> found(fields, job, now[slot].branches());
      case "SEARCHED" -> {
        searched.tries += number(fields, 1);
        searched.valid = Optional.of(searched.valid.orElse(0L) + number(fields, 2));
        searched.kept += number(fields, 3);
        reached(new long[] {number(fields, 4), number(fields, 5)});
        return Optional.of(Turns.Went.TO_ITS_END);
      }
      case "NOT-A-PROPERTY", "UNSTARTED", "ERROR" ->
          notSearched(fields[0], fields.length > 1 ? fields[1] : "", job);
      default -> {
        return Optional.empty();
      }
    }
    return Optional.of(Turns.Went.OVER);
  }

  private static long number(String[] fields, int at) {
    try {
      return at < fields.length ? Long.parseLong(fields[at]) : 0;
    } catch (NumberFormatException e) {
      return 0;
    }
  }

  /**
   * A counterexample {@code FOUND}: its id, the tries it took, and the branches reached; or a
   * failure the property already had, which stops no other search.
   */
  private void found(String[] fields, Job job, Optional<long[]> last) {
    searched.tries += number(fields, 2);
    last.ifPresent(this::reached);
    var id = Optional.of(fields.length > 1 ? fields[1] : "-").filter(said -> !said.equals("-"));
    var had = plan.before().met(job.id(), id);
    if (had.isPresent()) {
      searched.already.add(new Searched.Already(job.id(), job.name(), had.get()));
    } else {
      searched.found.add(new Searched.Found(job.id(), id));
      stopUnlessGoingOn();
    }
  }

  /** Stops every search at a find or a hang, unless the others go on past one. */
  private void stopUnlessGoingOn() {
    if (!plan.goesOn()) {
      stop.set(true);
    }
  }

  /** The most branches any search reached, of the most loaded. */
  private void reached(long[] said) {
    searched.reached = Optional.of(Math.max(searched.reached.orElse(0L), said[0]));
    searched.loaded = Optional.of(Math.max(searched.loaded.orElse(0L), said[1]));
  }

  /** A search that didn't run, said as a note; or a property that already failed. */
  private void notSearched(String said, String why, Job job) {
    if (said.equals("NOT-A-PROPERTY")) {
      searched.notes.add(job.name() + " isn't a property: it never called forAll");
    } else if (said.equals("UNSTARTED")) {
      searched.notes.add(job.name() + " didn't start: " + why);
    } else if (why.contains(BEFORE)) {
      var failure = why.substring(why.indexOf(BEFORE) + BEFORE.length()).replaceFirst("^: ", "");
      searched.already.add(new Searched.Already(job.id(), job.name(), failure));
    } else {
      searched.notes.add("the search of " + job.name() + " went wrong: " + why);
    }
  }

  /** The worker ended in the middle of a search: a hang, with its input written, or a crash. */
  private Optional<Turns.Went> ended(Worker worker, Job job) {
    var kind = worker.exit().filter(status -> status == 3).isPresent() ? "hang" : "crash";
    var written = newest(worker.files.resolve("fuzz"), kind);
    synchronized (this) {
      if (written.isPresent() && kind.equals("hang")) {
        searched.hangs.add(new Searched.Hang(job.id(), written.get()));
        stopUnlessGoingOn();
      } else if (written.isPresent()) {
        searched.crashes.add(written.get());
        searched.notes.add("the worker ended in the middle of " + job.name());
      } else {
        searched.notes.add(
            "the worker ended in the middle of " + job.name() + ", and left no input behind");
      }
    }
    return Optional.empty();
  }

  /** The newest file in {@code dir} named {@code <kind>-…}. */
  private static Optional<Path> newest(Path dir, String kind) {
    try (Stream<Path> files = Files.list(dir)) {
      return files
          .filter(file -> file.getFileName().toString().startsWith(kind + "-"))
          .max(Comparator.comparingLong(Slots::modified));
    } catch (IOException e) {
      return Optional.empty();
    }
  }

  private static long modified(Path file) {
    try {
      return Files.getLastModifiedTime(file).toMillis();
    } catch (IOException e) {
      return 0;
    }
  }
}
