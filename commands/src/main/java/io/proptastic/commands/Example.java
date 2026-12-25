package io.proptastic.commands;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;

/**
 * {@code example}: a counterexample kept as an {@code .example(…)} in the property's code, only
 * when a person says so, as proptastic-rs's {@code example.rs} keeps it.
 *
 * <ul>
 *   <li>Bare, it lists what's waiting: each counterexample saved, and each proposal.
 *   <li>With an id it pins it: the failure's pin line and {@code .via("proptastic: ID")}, on a line
 *       of its own in the chain, then the property alone, replaying only, so a line that doesn't
 *       compile is taken out again ({@code pin-not-compiling}). A plugin pins before its build and
 *       reads how the example did after it ({@link #pin}, {@link #checked}).
 *   <li>{@code --propose --reason=WHY} records it in {@code .proptastic/proposals.yaml}, for a
 *       person to {@code --accept}; {@code --remove} takes back a proposal, or the line pinned;
 *       {@code --prune} drops what's waiting for a property gone or a line changed.
 * </ul>
 *
 * <p>With {@code CI} set, pinning and accepting are refused ({@code ci-refused}): CI doesn't edit
 * source. Every action says how to undo it.
 *
 * @param asked what was asked: {@code id} and the options
 * @param said how the answer is written
 * @param ci whether {@code CI} is set
 */
public record Example(Options asked, Run.Said said, boolean ci) {
  /**
   * What's known before the build: the properties, what's waiting, the project, where the command
   * was typed, and the pin to make, if it pins.
   */
  public static final class Plan {
    final List<Module.Known> known;
    final Waiting waiting;
    final Path project;
    final Path cwd;
    private final Optional<Pending> pending;

    Plan(
        List<Module.Known> known,
        Waiting waiting,
        Path project,
        Path cwd,
        Optional<Pending> pending) {
      this.known = known;
      this.waiting = waiting;
      this.project = project;
      this.cwd = cwd;
      this.pending = pending;
    }

    /** The pin to make before the build, which runs its property; none when it answers alone. */
    public Optional<Pending> pending() {
      return pending;
    }
  }

  /**
   * A pin to make: its id, the property, where its {@code forAll} is, the code on that line when it
   * was proposed (none for a counterexample pinned now), the pin line and the counterexample.
   */
  public record Pending(
      String id,
      Module.Known known,
      Manifest.At at,
      Optional<String> code,
      String pin,
      String counterexample) {
    String lineToPaste() {
      return Pin.pinned(pin, id);
    }
  }

  /**
   * A pin made: the file and its text before, as shown from where the command was typed, the line
   * it's on and the line as inserted.
   */
  public record Pinned(
      Pending pending, Path file, String before, String shown, int line, String inserted) {}

  /** What's waiting, and the pin to make, of the properties {@code modules}' manifests have. */
  public Plan plan(List<Module> modules, Path project, Path cwd) {
    var known = Module.known(modules);
    var waiting = Waiting.read(known, project);
    var id = asked.value("id");
    Optional<Pending> pending = Optional.empty();
    if (id.isPresent() && !asked.flag("remove") && !asked.flag("propose")) {
      refusedInCi(id.get());
      pending = Optional.of(pending(id.get(), known, waiting));
    }
    return new Plan(known, waiting, project, cwd, pending);
  }

  private Pending pending(String id, List<Module.Known> known, Waiting waiting) {
    if (asked.flag("accept")) {
      var proposal =
          waiting.proposals.stream()
              .filter(each -> each.id().equals(id))
              .findFirst()
              .orElseThrow(() -> notProposed(id, waiting));
      return proposed(proposal, known);
    }
    return saved(waiting.saved(id).orElseThrow(() -> unknownId(id, waiting)));
  }

  /** The answer of everything but a pin: the list, a prune, a removal or a proposal. */
  public Run.Answer answer(Plan plan) {
    var id = asked.value("id");
    if (id.isEmpty()) {
      return done(asked.flag("prune") ? prune(plan) : listed(plan.waiting));
    }
    if (asked.flag("remove")) {
      return done(remove(id.get(), plan));
    }
    return done(propose(id.get(), asked.value("reason").orElse(""), plan));
  }

  private static Run.Answer done(String stdout) {
    return new Run.Answer(stdout, "", 0);
  }

  /** A counterexample saved, its property, its id, and the failure that saved it. */
  record Saved(
      Module.Known known,
      Counterexamples.Saved counterexample,
      String id,
      Optional<Event.Failed> failed) {
    static Saved of(Module.Known known, Counterexamples.Saved counterexample) {
      var id = counterexample.idFor(known.property().id());
      var failed =
          Event.read(known.module().files(), known.property().id())
              .filter(Event.Failed.class::isInstance)
              .map(Event.Failed.class::cast)
              .filter(event -> event.id().filter(id::equals).isPresent());
      return new Saved(known, counterexample, id, failed);
    }
  }

  /**
   * What's waiting for a person: each counterexample saved for a property the manifests have, the
   * files no property is saved under, and each proposal.
   */
  record Waiting(List<Saved> saved, List<Path> orphans, List<Proposals.Proposal> proposals) {
    static Waiting read(List<Module.Known> known, Path project) {
      var saved = new ArrayList<Saved>();
      var orphans = new ArrayList<Path>();
      var modules = new LinkedHashSet<Module>();
      known.forEach(each -> modules.add(each.module()));
      for (var module : modules) {
        for (var counterexample : Counterexamples.readAll(module.files()).saved()) {
          var owner =
              known.stream()
                  .filter(each ->
                      each.module().equals(module)
                          && Counterexamples.file(module.files(), each.property().id())
                              .equals(counterexample.file()))
                  .findFirst();
          if (owner.isPresent()) {
            saved.add(Saved.of(owner.get(), counterexample));
          } else {
            orphans.add(counterexample.file());
          }
        }
      }
      return new Waiting(saved, orphans, Proposals.read(project));
    }

    Optional<Saved> saved(String id) {
      return saved.stream().filter(each -> each.id().equals(id)).findFirst();
    }

    /** Every id there is, saved or proposed. */
    List<String> ids() {
      var ids = new ArrayList<String>();
      saved.forEach(each -> ids.add(each.id()));
      proposals.forEach(each -> ids.add(each.id()));
      return ids;
    }
  }

  /** What's waiting, listed: the counterexamples, then the proposals, then what to run. */
  private String listed(Waiting waiting) {
    if (waiting.saved().isEmpty() && waiting.proposals().isEmpty()) {
      return "nothing is waiting: no counterexample is saved, and no example is proposed.\n";
    }
    var out = new StringBuilder();
    if (!waiting.saved().isEmpty()) {
      out.append(heading(" Counterexamples "));
      waiting.saved().forEach(saved -> out.append(savedLine(saved)));
      out.append('\n');
    }
    if (!waiting.proposals().isEmpty()) {
      out.append(heading(" Proposed "));
      waiting.proposals().forEach(proposal -> out.append(proposedLine(proposal)));
      out.append('\n');
    }
    return out.append(' ')
        .append(Text.paint(said.color(), Text.BLUE, "Next:"))
        .append(' ')
        .append(next(waiting))
        .append('\n')
        .toString();
  }

  /** A counterexample saved: its id, its property and its input, then its pin line. */
  private String savedLine(Saved saved) {
    boolean color = said.color();
    var input = saved.failed().map(Event.Failed::input).orElse("");
    var pin = saved.failed().flatMap(Event.Failed::pin).orElse("");
    var line =
        "  "
            + Text.paint(color, Text.CYAN, saved.id())
            + "  "
            + Text.paint(color, Text.BOLD, Module.shown(saved.known().property()))
            + "  "
            + oneLine(input)
            + "\n";
    return pin.isEmpty() ? line : line + "             pin it: " + pin + "\n";
  }

  /** A proposal: its id, its property and its input, then why it was proposed. */
  private String proposedLine(Proposals.Proposal proposal) {
    boolean color = said.color();
    return "  "
        + Text.paint(color, Text.CYAN, proposal.id())
        + "  "
        + Text.paint(color, Text.BOLD, headerOf(proposal.property()))
        + "  "
        + oneLine(proposal.counterexample())
        + "\n             reason: "
        + proposal.reason()
        + "\n";
  }

  /** What to run next: accept the first proposal, else pin or propose the first counterexample. */
  private String next(Waiting waiting) {
    var spelling = said.spelling();
    if (!waiting.proposals().isEmpty()) {
      return spelling.command("example", "--id=" + waiting.proposals().get(0).id(), "--accept");
    }
    var id = "--id=" + waiting.saved().get(0).id();
    return spelling.command("example", id)
        + " · or propose: "
        + spelling.command("example", id, "--propose", "--reason=\"<why>\"");
  }

  private String heading(String name) {
    var rule = Text.RULE.repeat(Text.RULE_WIDTH - name.length());
    return Text.paint(said.color(), Text.BOLD, name + rule) + "\n\n";
  }

  /** A counterexample's text on one line: a stateful test's steps joined by {@code ·}. */
  private static String oneLine(String text) {
    return String.join(
        " · ", text.lines().map(String::strip).filter(line -> !line.isEmpty()).toList());
  }

  /** {@code com.example.SortTest#sortKeepsSize()} as a failure's header: {@code SortTest#…}. */
  static String headerOf(String id) {
    int hash = id.indexOf('#');
    var className = hash < 0 ? id : id.substring(0, hash);
    var method = hash < 0 ? "" : id.substring(hash + 1);
    int last = Math.max(className.lastIndexOf('.'), className.lastIndexOf('$'));
    int paren = method.indexOf('(');
    return className.substring(last + 1) + "#" + (paren < 0 ? method : method.substring(0, paren));
  }

  private Pending saved(Saved saved) {
    var property = saved.known().property();
    var pin = saved.failed().flatMap(Event.Failed::pin);
    if (pin.isEmpty()) {
      throw noPinLine(saved.id(), property.id());
    }
    if (property.at().isEmpty()) {
      throw whereUnknown(saved.id(), pin.get());
    }
    return new Pending(
        saved.id(),
        saved.known(),
        property.at().get(),
        Optional.empty(),
        pin.get(),
        saved.failed().map(Event.Failed::input).orElse(""));
  }

  private Pending proposed(Proposals.Proposal proposal, List<Module.Known> known) {
    var owner =
        known.stream().filter(each -> each.property().id().equals(proposal.property())).findFirst();
    if (owner.isEmpty()) {
      throw Failure.Code.PIN_REFUSED.with(
          proposal.id()
              + " was proposed for "
              + proposal.property()
              + ", which the manifests no longer have: it's gone or renamed, so proptastic changed"
              + " nothing. Paste this line into its chain yourself, then take the proposal back:\n  "
              + Pin.pinned(proposal.pin(), proposal.id())
              + "\n  "
              + said.spelling().command("example", "--id=" + proposal.id(), "--remove"));
    }
    if (proposal.at().isEmpty()) {
      throw whereUnknown(proposal.id(), proposal.pin());
    }
    return new Pending(
        proposal.id(),
        owner.get(),
        proposal.at().get(),
        Optional.of(proposal.code()),
        proposal.pin(),
        proposal.counterexample());
  }

  /** With {@code CI} set, pinning and accepting are refused: CI doesn't edit source. */
  private void refusedInCi(String id) {
    if (!ci) {
      return;
    }
    throw Failure.Code.CI_REFUSED.with(
        "CI is set, and CI doesn't edit source, so "
            + id
            + " wasn't pinned: pin it on your machine. To propose it for a person to accept"
            + " instead:\n  "
            + said.spelling().command("example", "--id=" + id, "--propose", "--reason=\"<why>\""));
  }

  /** Pins {@code pending} in its source, as the build that checks it is about to run. */
  public Pinned pin(Plan plan, Pending pending) {
    var module = pending.known().module();
    var file = Explain.source(module.dir(), pending.at().path());
    if (file.isEmpty()) {
      throw refused(pending, pending.at().path() + " isn't there now");
    }
    var shown = Reports.shown(file.get(), plan.cwd);
    var before =
        text(file.get()).orElseThrow(() -> Failure.Code.DISK.with("couldn't read " + shown));
    int line = lineNow(before, pending.at(), pending.code());
    unchanged(pending, before, line, shown);
    Pin.Pinned made;
    try {
      made = Pin.insert(before, line, pending.pin(), pending.id());
    } catch (Pin.Refused why) {
      throw refused(pending, "in " + shown + ":" + line + ", " + why.said());
    }
    write(file.get(), made.text(), shown);
    return new Pinned(pending, file.get(), before, shown, made.line(), made.inserted());
  }

  /** Refuses a proposal whose line isn't the code it was proposed on. */
  private void unchanged(Pending pending, String source, int line, String shown) {
    if (pending.code().isEmpty()) {
      return;
    }
    var code = pending.code().get().strip();
    var now = lineOf(source, line);
    if (!now.filter(code::equals).isPresent()) {
      throw refused(
          pending,
          "line "
              + line
              + " of "
              + shown
              + " isn't what was proposed now, which was `"
              + code
              + "`");
    }
  }

  /** How the build that ran the property alone, replaying only, went. */
  public record Check(String ran, long start, boolean passed, List<String> tail) {}

  /**
   * The answer once the build has checked the pin: how the example did, the counterexample and any
   * proposal cleared; or, with no event and the build failed, the pin taken out again.
   */
  public Run.Answer checked(Plan plan, Pinned pinned, Check check) {
    var property = pinned.pending().known().property();
    var verdict = verdict(pinned, check).orElseThrow(() -> undone(pinned, check));
    cleared(pinned.pending(), plan);
    var place = pinned.shown() + ":" + pinned.line();
    var id = pinned.pending().id();
    return done(
        "pinned "
            + Text.paint(said.color(), Text.CYAN, id)
            + " in "
            + Text.paint(said.color(), Text.CYAN, place)
            + ", "
            + Module.shown(property)
            + ":\n  "
            + pinned.inserted().stripLeading()
            + "\n"
            + verdict
            + "\n\nTo take it out again:\n  "
            + said.spelling().command("example", "--id=" + id, "--remove")
            + "\n");
  }

  /** The example passed, and the property then failed some other way (decision 218). */
  private static String inconclusive(Event.Inconclusive ended) {
    return "passes on it, but the property failed with no counterexample"
        + FuzzAnswer.colon(ended.rendered());
  }

  /** How the example did, from the event the check wrote; none with none and the build failed. */
  private static Optional<String> verdict(Pinned pinned, Check check) {
    var known = pinned.pending().known();
    var event =
        Event.read(known.module().files(), known.property().id())
            .filter(found -> found.startedSince(check.start()));
    var ran = "and " + check.ran();
    if (event.filter(Event.Passed.class::isInstance).isPresent()) {
      return Optional.of(
          ran + " passes with it: the fix is in, and it stays checked first every run.");
    }
    if (event.filter(Event.Failed.class::isInstance).isPresent()) {
      return Optional.of(
          ran
              + " still fails on it, as saved: fix the code, and it's checked first every run"
              + " until then.");
    }
    if (event.orElse(null) instanceof Event.Inconclusive ended) {
      return Optional.of(ran + " " + inconclusive(ended));
    }
    return check.passed()
        ? Optional.of(ran + " passed, though it wrote no event for the property: check it ran.")
        : Optional.empty();
  }

  /**
   * The pin taken out again, as the build failed before the property ran, as when its line didn't
   * compile: the failure that says so.
   */
  public Failure undone(Pinned pinned, Check check) {
    write(pinned.file(), pinned.before(), pinned.shown());
    var lines =
        check.tail().stream().filter(line -> !line.isBlank()).map(line -> "  " + line).toList();
    var tail = check.tail().isEmpty() ? "" : " Its last lines:\n" + String.join("\n", lines) + "\n";
    return Failure.Code.PIN_NOT_COMPILING.with(
        "the line pinning "
            + pinned.pending().id()
            + " in "
            + pinned.shown()
            + " didn't compile, or the build failed before the property ran, so it was taken out"
            + " again."
            + tail
            + "To see why, pin it yourself and run:\n  "
            + pinned.pending().lineToPaste()
            + "\n  "
            + check.ran());
  }

  private Failure refused(Pending pending, String why) {
    return Failure.Code.PIN_REFUSED.with(
        pending.id()
            + " wasn't pinned, as "
            + why
            + ": proptastic changed nothing. Paste this line into the chain of "
            + Module.shown(pending.known().property())
            + " yourself:\n  "
            + pending.lineToPaste());
  }

  private Failure noPinLine(String id, String property) {
    return Failure.Code.PIN_REFUSED.with(
        id
            + " has no pin line to insert: the failure of "
            + headerOf(property)
            + " that saved it printed none, as its input has no source form, or its event is from"
            + " another run. Run it again to see its failure:\n  "
            + said.spelling().command("run", "--only=" + Text.quoted(property)));
  }

  private static Failure whereUnknown(String id, String pin) {
    return Failure.Code.PIN_REFUSED.with(
        id
            + " wasn't pinned, as the manifest doesn't say where its forAll is: proptastic changed"
            + " nothing. Paste this line into its chain yourself:\n  "
            + Pin.pinned(pin, id));
  }

  private static void write(Path file, String text, String shown) {
    try {
      Files.writeString(file, text, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw Failure.Code.DISK.with("couldn't write " + shown + ": " + e.getMessage());
    }
  }

  /** Once pinned, the counterexample and any proposal for it are done with. */
  private static void cleared(Pending pending, Plan plan) {
    plan.waiting
        .saved(pending.id())
        .ifPresent(saved -> {
          try {
            Files.deleteIfExists(saved.counterexample().file());
          } catch (IOException e) {
            // as the CLI: a counterexample left is replayed and passes, or fails, again
          }
        });
    var kept = without(plan.waiting.proposals(), pending.id());
    if (kept.size() != plan.waiting.proposals().size()) {
      Proposals.write(plan.project, kept);
    }
  }

  private static List<Proposals.Proposal> without(List<Proposals.Proposal> proposals, String id) {
    return proposals.stream().filter(each -> !each.id().equals(id)).toList();
  }

  /** Records {@code id} in the proposals, for a person to accept, with all it takes to pin it. */
  private String propose(String id, String reason, Plan plan) {
    var waiting = plan.waiting;
    var saved = waiting.saved(id).orElseThrow(() -> unknownId(id, waiting));
    var pending = saved(saved);
    var kept = new ArrayList<>(without(waiting.proposals(), id));
    kept.add(proposal(saved, pending, reason));
    Proposals.write(plan.project, kept);
    var spelling = said.spelling();
    return "proposed "
        + id
        + " for "
        + Module.shown(saved.known().property())
        + ", in "
        + Proposals.FILE
        + ":\n  "
        + pending.lineToPaste()
        + "\nfor a person to accept, once the pull request is reviewed:\n  "
        + spelling.command("example", "--id=" + id, "--accept")
        + "\nTo take it back:\n  "
        + spelling.command("example", "--id=" + id, "--remove")
        + "\n";
  }

  /** The proposal of {@code saved}: all it takes to pin it after a clean. */
  private static Proposals.Proposal proposal(Saved saved, Pending pending, String reason) {
    var text =
        Explain.source(saved.known().module().dir(), pending.at().path())
            .flatMap(Example::text)
            .orElse("");
    int line = lineNow(text, pending.at(), Optional.empty());
    var failed = saved.failed();
    boolean searched = failed.filter(each -> each.rendered().contains("of a search")).isPresent();
    return new Proposals.Proposal(
        pending.id(),
        saved.known().property().id(),
        Optional.of(new Manifest.At(pending.at().path(), line)),
        lineOf(text, line).orElse(""),
        pending.pin(),
        pending.counterexample(),
        searched ? "fuzz" : "run",
        failed.map(each -> each.fixed().started()).orElse(""),
        failed.flatMap(Event.Failed::seed).orElseGet(() -> saved.counterexample().seedText()),
        reason);
  }

  private static Optional<String> text(Path file) {
    try {
      return Optional.of(Files.readString(file, StandardCharsets.UTF_8));
    } catch (IOException e) {
      return Optional.empty();
    }
  }

  /** The code on line {@code line} of {@code text}, from 1. */
  private static Optional<String> lineOf(String text, int line) {
    var lines = text.lines().toList();
    return line >= 1 && line <= lines.size()
        ? Optional.of(lines.get(line - 1).strip())
        : Optional.empty();
  }

  /**
   * The line of {@code text} that {@code at}'s chain starts on now: {@code at}'s own, unless pins
   * put in above it since moved it down, as the manifest has each line as its property's last run
   * found it. The line is known by {@code code}, what was on it when it was proposed, else by the
   * call a chain starts with.
   */
  private static int lineNow(String text, Manifest.At at, Optional<String> code) {
    return Pin.nowAt(
        text,
        (int) at.line(),
        now -> code.map(was -> now.strip().equals(was.strip())).orElse(now.contains("forAll(")));
  }

  /** Takes back the proposal {@code id}, or the line proptastic pinned for it, if unchanged. */
  private String remove(String id, Plan plan) {
    var proposals = plan.waiting.proposals();
    if (proposals.stream().anyMatch(each -> each.id().equals(id))) {
      Proposals.write(plan.project, without(proposals, id));
      return "took back the proposal "
          + id
          + ", from "
          + Proposals.FILE
          + ". To propose it again, while its counterexample is saved:\n  "
          + said.spelling().command("example", "--id=" + id, "--propose", "--reason=\"<why>\"")
          + "\n";
    }
    return unpinned(id, plan);
  }

  /** Takes out the line pinning {@code id}, in whichever properties' source it is, if unchanged. */
  private String unpinned(String id, Plan plan) {
    Optional<String> changed = Optional.empty();
    for (var file : sources(plan.known)) {
      var text = text(file).orElse("");
      var shown = Reports.shown(file, plan.cwd);
      var removed = Pin.remove(text, id);
      if (removed.isPresent()) {
        write(file, removed.get().text(), shown);
        var found = removed.get().found();
        return "took out the line pinning "
            + id
            + ", "
            + shown
            + ":"
            + found.line()
            + ":\n  "
            + found.text().strip()
            + "\nTo put it back, paste it into the chain again.\n";
      }
      changed = Pin.mentions(text, id) ? Optional.of(shown) : changed;
    }
    throw notThere(id, changed);
  }

  private Failure notThere(String id, Optional<String> changed) {
    if (changed.isPresent()) {
      return Failure.Code.NOT_THERE.with(
          "the line pinning "
              + id
              + " in "
              + changed.get()
              + " has changed since proptastic pinned it, so it wasn't taken out: take it out"
              + " yourself, the line with .via(\"proptastic: "
              + id
              + "\").");
    }
    return Failure.Code.NOT_THERE.with(
        "there's no proposal "
            + id
            + ", and no line pinning it in the properties' sources. To see what's waiting:\n  "
            + said.spelling().command("example"));
  }

  /** Each source file a property the manifests have is in, once, in order. */
  private static List<Path> sources(List<Module.Known> known) {
    var files = new TreeSet<Path>();
    for (var each : known) {
      each.property()
          .at()
          .flatMap(at -> Explain.source(each.module().dir(), at.path()))
          .ifPresent(files::add);
    }
    return List.copyOf(files);
  }

  /**
   * Drops the counterexamples whose property has gone, and the proposals whose property has gone or
   * whose line changed.
   */
  private static String prune(Plan plan) {
    var waiting = plan.waiting;
    for (var orphan : waiting.orphans()) {
      try {
        Files.deleteIfExists(orphan);
      } catch (IOException e) {
        // as the CLI: one it can't delete is said again next prune
      }
    }
    var kept = waiting.proposals().stream().filter(each -> holds(each, plan.known)).toList();
    var dropped =
        waiting.proposals().stream()
            .filter(each -> !kept.contains(each))
            .map(Proposals.Proposal::id)
            .toList();
    if (!dropped.isEmpty()) {
      Proposals.write(plan.project, kept);
    }
    return "pruned "
        + Text.counted(waiting.orphans().size(), "counterexample", "counterexamples")
        + " whose property has gone, and "
        + Text.counted(dropped.size(), "proposal", "proposals")
        + " whose property has gone or whose line changed"
        + (dropped.isEmpty() ? "" : ": " + Text.listed(dropped))
        + ". A prune has no undo: a run saves a counterexample again when its property fails.\n";
  }

  /** Whether {@code proposal}'s property is still there, and its line unchanged. */
  private static boolean holds(Proposals.Proposal proposal, List<Module.Known> known) {
    var owner =
        known.stream().filter(each -> each.property().id().equals(proposal.property())).findFirst();
    if (owner.isEmpty()) {
      return false;
    }
    if (proposal.at().isEmpty()) {
      return true;
    }
    var at = proposal.at().get();
    return Explain.source(owner.get().module().dir(), at.path())
        .flatMap(Example::text)
        .flatMap(text -> lineOf(text, lineNow(text, at, Optional.of(proposal.code()))))
        .filter(proposal.code().strip()::equals)
        .isPresent();
  }

  /** {@code id} names no counterexample saved: the ids there are. */
  private Failure unknownId(String id, Waiting waiting) {
    var ids = waiting.ids();
    var known =
        ids.isEmpty()
            ? "No counterexample is saved now: a run saves one when a property fails."
            : "The ids waiting: " + Text.listed(ids) + ".";
    return Failure.Code.UNKNOWN_ID.with(
        "no counterexample saved has the id "
            + id
            + ". "
            + known
            + " To see what's waiting:\n  "
            + said.spelling().command("example"));
  }

  /** {@code --accept} names an id that isn't proposed. */
  private Failure notProposed(String id, Waiting waiting) {
    if (waiting.saved(id).isPresent()) {
      return Failure.Code.NOT_PROPOSED.with(
          id
              + " isn't proposed: it's a counterexample saved, which a person pins as it is. To pin"
              + " it:\n  "
              + said.spelling().command("example", "--id=" + id));
    }
    return Failure.Code.NOT_PROPOSED.with(
        id
            + " isn't proposed, so there's nothing to accept. To see what's waiting:\n  "
            + said.spelling().command("example"));
  }
}
