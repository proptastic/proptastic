package io.proptastic.commands;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * {@code corpus}: the inputs kept, {@code .proptastic/corpus/} (decision 58), as proptastic-rs's
 * {@code corpus.rs} keeps them. It says {@code inputs kept}, never coverage: a count of inputs is
 * no measure of what they reach.
 *
 * <ul>
 *   <li>Bare, each property's entries, how many are stale, and the orphans, directories no property
 *       in the manifests uses, each with its likely cause, never dropped unsaid.
 *   <li>{@code --merge=DIR} copies another corpus's entries in, such as CI's.
 *   <li>{@code --prune} drops the orphans; re-keys the stale entries that still decode, the build
 *       running their properties with {@code PROPTASTIC_CORPUS_REKEY=true} first ({@link
 *       Plan#stale}), and drops the rest; keeps a minimal cover from mutastic's record ({@code
 *       PROPTASTIC_CORPUS_MATRIX}), or says it needs one; and holds each property to {@value #CAP}.
 * </ul>
 *
 * <p>It ends with {@code the corpus is a cache; a fuzz run rebuilds it}.
 *
 * @param asked what was asked: {@code only}, {@code skip}, {@code merge}, {@code prune} and the
 *     format
 * @param args the line as typed, the CLI's words, the command first
 * @param said how the answer is written
 * @param environment the build's {@code PROPTASTIC_*} variables and settings
 * @param cwd where the command was typed
 */
public record Corpus(
    Options asked, List<String> args, Run.Said said, Map<String, String> environment, Path cwd) {
  /** The most entries a property keeps after a prune. */
  public static final int CAP = 16;

  /** What every answer ends with. */
  public static final String CACHE = "the corpus is a cache; a fuzz run rebuilds it";

  /** One property chosen, its corpus root, and its directory as read. */
  record Owned(Module.Known known, Path root, CorpusFiles.Kept kept) {}

  /** The corpus as it is: each property chosen and the inputs it keeps, and the orphans. */
  static final class Held {
    final List<Owned> kept = new ArrayList<>();
    final List<CorpusFiles.Kept> orphans = new ArrayList<>();
    final List<Path> roots = new ArrayList<>();

    /** The names of the directories of the properties not chosen, which a merge leaves out. */
    final Set<String> unchosen = new HashSet<>();
  }

  /** What's known before the build: the properties, those chosen, and the corpus as it is. */
  public static final class Plan {
    final List<Module.Known> known;
    final Held held;

    Plan(List<Module.Known> known, Held held) {
      this.known = known;
      this.held = held;
    }

    /**
     * The properties a prune runs first, with {@code PROPTASTIC_CORPUS_REKEY=true} and no tries, so
     * the library re-keys their stale entries that still decode; none but for a prune.
     */
    public List<Module.Known> stale() {
      return held.kept.stream()
          .filter(
              owned -> Corpus.stale(owned.kept().entries(), owned.known().property().domains()) > 0)
          .map(Owned::known)
          .toList();
    }
  }

  /** What a plugin says as it runs {@link Plan#stale}'s properties: {@code ran}. */
  public static String rekeying(String ran) {
    return "proptastic: running the properties with stale inputs, to keep those that still"
        + " decode: "
        + ran
        + "\n";
  }

  /** Whether the corpus is off here, so there's nothing to read. */
  private boolean off() {
    return "off".equals(environment.get("PROPTASTIC_CORPUS"));
  }

  /** The corpus as it is, of the properties {@code modules}' manifests have, those chosen. */
  public Plan plan(List<Module> modules) {
    var known = Module.known(modules);
    var held = new Held();
    if (off() || known.isEmpty()) {
      return new Plan(known, held);
    }
    var chosen = new Select(known, args, said.spelling()).selected(asked);
    var roots = new TreeSet<Path>();
    known.forEach(each -> roots.add(root(each.module())));
    held.roots.addAll(roots);
    read(known, chosen, held);
    for (var each : chosen) {
      if (held.kept.stream().noneMatch(owned -> owned.known().equals(each))) {
        var root = root(each.module());
        var dir = CorpusFiles.dir(root, each.property().key());
        held.kept.add(
            new Owned(each, root, new CorpusFiles.Kept(dir, Optional.empty(), List.of())));
      }
    }
    leaveOut(known, chosen, held);
    return new Plan(known, held);
  }

  /**
   * The names of the directories a merge leaves out: those of the properties not chosen, but any a
   * chosen one's directory has too, as two modules' properties can share a name.
   */
  private void leaveOut(List<Module.Known> known, List<Module.Known> chosen, Held held) {
    known.stream()
        .filter(each -> !chosen.contains(each))
        .map(each -> CorpusFiles.dir(root(each.module()), each.property().key()).getFileName())
        .forEach(name -> held.unchosen.add(name.toString()));
    held.kept.forEach(owned -> held.unchosen.remove(owned.kept().dir().getFileName().toString()));
  }

  /** Each directory under {@code held}'s roots: a chosen property's, or an orphan. */
  private void read(List<Module.Known> known, List<Module.Known> chosen, Held held) {
    for (var root : held.roots) {
      for (var dir : CorpusFiles.read(root)) {
        var owner = owner(known, root, dir.dir());
        if (owner.isEmpty()) {
          held.orphans.add(dir);
        } else if (chosen.contains(owner.get())) {
          held.kept.add(new Owned(owner.get(), root, dir));
        }
      }
    }
  }

  /** The property whose corpus directory under {@code root} is {@code dir}. */
  private Optional<Module.Known> owner(List<Module.Known> known, Path root, Path dir) {
    return known.stream()
        .filter(each ->
            root(each.module()).equals(root)
                && CorpusFiles.dir(root, each.property().key()).equals(dir))
        .findFirst();
  }

  /**
   * The corpus root of {@code module}: {@code PROPTASTIC_CORPUS}, from the module's directory when
   * it's relative, else {@code .proptastic/corpus} in it.
   */
  private Path root(Module module) {
    return root(module, environment);
  }

  /** {@code module}'s corpus root under {@code environment}, as {@link #root(Module)} says. */
  static Path root(Module module, Map<String, String> environment) {
    return module.dir().resolve(environment.getOrDefault("PROPTASTIC_CORPUS", CorpusFiles.DIR));
  }

  /** Shows, merges or prunes the corpus, the build having re-keyed what a prune asked. */
  public Run.Answer answer(Plan plan, Path project) {
    if (off()) {
      return done(
          "the corpus is off here: PROPTASTIC_CORPUS is off, so no inputs are kept.\n\n"
              + CACHE
              + "\n");
    }
    if (plan.known.isEmpty()) {
      return done(
          "proptastic knows no property here yet, so it can't tell whose inputs are whose: a first"
              + " run registers them.\n  "
              + said.spelling().command("run")
              + "\n\n"
              + CACHE
              + "\n");
    }
    var merge = asked.value("merge");
    if (merge.isPresent()) {
      return done(merge(merge.get(), plan.held, project));
    }
    if (asked.flag("prune")) {
      return done(prune(plan));
    }
    return done(shown(plan.held));
  }

  private static Run.Answer done(String stdout) {
    return new Run.Answer(stdout, "", 0);
  }

  /** How many of {@code entries} are stale under the domains of shape {@code domains}. */
  static int stale(List<CorpusFiles.Entry> entries, String domains) {
    var fingerprint = CorpusFiles.fingerprint(domains);
    return (int) entries.stream().filter(entry -> entry.staleUnder(fingerprint)).count();
  }

  /** The corpus, shown: each property's inputs, the orphans with their cause, then the facts. */
  private String shown(Held held) {
    var out = new StringBuilder(heading(" Inputs kept ")).append(rows(held));
    if (!held.orphans.isEmpty()) {
      out.append('\n').append(orphans(held.orphans));
      out.append("\n  ")
          .append(Text.paint(said.color(), Text.CYAN, said.spelling().command("corpus", "--prune")))
          .append(" drops them; nothing does it unasked.\n");
    }
    out.append('\n').append(facts(held)).append('\n').append(CACHE).append('\n');
    return out.toString();
  }

  /** Each property chosen, a line: its inputs kept and how many are stale, in order of name. */
  private String rows(Held held) {
    var rows = new TreeMap<String, String>(JsonOut.BY_CODE_POINT);
    for (var owned : held.kept) {
      var entries = owned.kept().entries();
      int stale = stale(entries, owned.known().property().domains());
      var kept = entries.isEmpty() ? "none" : inputs(entries.size());
      rows.put(
          Module.shown(owned.known().property()),
          stale > 0 ? kept + " · " + Text.thousands(stale) + " stale" : kept);
    }
    int width = rows.keySet().stream().mapToInt(Corpus::length).max().orElse(0);
    var out = new StringBuilder();
    rows.forEach((name, kept) ->
        out.append("  ")
            .append(Text.paint(said.color(), Text.BOLD, name))
            .append(" ".repeat(width - length(name)))
            .append("  ")
            .append(kept)
            .append('\n'));
    return out.toString();
  }

  private static int length(String text) {
    return text.codePointCount(0, text.length());
  }

  private static String inputs(long count) {
    return Text.counted(count, "input", "inputs");
  }

  private String heading(String name) {
    var rule = Text.RULE.repeat(Text.RULE_WIDTH - name.length());
    return Text.paint(said.color(), Text.BOLD, name + rule) + "\n\n";
  }

  /** A directory's key: its {@code property.txt}'s, else its own name. */
  private static String keyOf(CorpusFiles.Kept kept) {
    return kept.property()
        .map(CorpusFiles.Description::key)
        .filter(key -> !key.isEmpty())
        .orElseGet(() -> String.valueOf(kept.dir().getFileName()));
  }

  /** Why a directory is likely an orphan: an id changed or gone, else a test renamed. */
  private static String cause(CorpusFiles.Kept kept) {
    return keyOf(kept).startsWith("id.")
        ? "an .id(…) changed, or its property is gone"
        : "renamed tests? give them .id(…)";
  }

  /** The orphans, headed by their count and likely cause, each with its inputs. */
  private String orphans(List<CorpusFiles.Kept> orphans) {
    var causes = new TreeSet<String>(JsonOut.BY_CODE_POINT);
    orphans.forEach(orphan -> causes.add(cause(orphan)));
    var counted = Text.counted(orphans.size(), "orphan", "orphans");
    var head =
        causes.size() == 1
            ? counted + ": " + causes.first()
            : counted + ", directories no property here uses";
    return " "
        + Text.paint(said.color(), Text.AMBER, "!")
        + " "
        + head
        + "\n"
        + orphanLines(orphans, causes.size() > 1);
  }

  /** An orphan a line: its key, padded, its inputs, and its cause when they differ. */
  private static String orphanLines(List<CorpusFiles.Kept> orphans, boolean causes) {
    var keys = orphans.stream().map(Corpus::keyOf).toList();
    int width = keys.stream().mapToInt(Corpus::length).max().orElse(0);
    var out = new StringBuilder();
    for (int index = 0; index < orphans.size(); index++) {
      var key = keys.get(index);
      out.append("    ")
          .append(key)
          .append(" ".repeat(width - length(key)))
          .append("  ")
          .append(inputs(orphans.get(index).entries().size()))
          .append(causes ? ": " + cause(orphans.get(index)) : "")
          .append('\n');
    }
    return out.toString();
  }

  /** The facts: where the corpus is, and what it keeps. */
  private String facts(Held held) {
    long total = held.kept.stream().mapToLong(owned -> owned.kept().entries().size()).sum();
    long with = held.kept.stream().filter(owned -> !owned.kept().entries().isEmpty()).count();
    long stale =
        held.kept.stream()
            .mapToLong(owned -> stale(owned.kept().entries(), owned.known().property().domains()))
            .sum();
    var kept =
        new StringBuilder(inputs(total))
            .append(" kept for ")
            .append(Text.counted(with, "property", "properties"));
    if (stale > 0) {
      kept.append(" · ").append(Text.thousands(stale)).append(" stale");
    }
    if (!held.orphans.isEmpty()) {
      kept.append(" · ").append(Text.counted(held.orphans.size(), "orphan", "orphans"));
    }
    var places = held.roots.stream().map(root -> Reports.shown(root, cwd)).toList();
    return "  Corpus  " + String.join(" · ", places) + "\n    Kept  " + kept + "\n";
  }

  /**
   * Copies another corpus's entries in: each into the directory of the property with its key, or as
   * it's named under the project's corpus; an entry already kept, by its name, is left, and so are
   * those of a property {@code --only} or {@code --skip} leaves out.
   */
  private String merge(String dir, Held held, Path project) {
    var from = cwd.resolve(dir);
    if (!Files.isDirectory(from)) {
      throw Failure.Code.NO_DIRECTORY.with(
          "--merge="
              + dir
              + " names no directory, so there's nothing to merge. It takes a corpus's directory,"
              + " such as CI's downloaded artifact:\n  "
              + said.spelling().command("corpus", "--merge=<dir>"));
    }
    var fallback = held.roots.isEmpty() ? project.resolve(CorpusFiles.DIR) : held.roots.get(0);
    long added = 0;
    long had = 0;
    var into = new TreeSet<Path>();
    for (var theirs : chosen(held, from)) {
      var target = target(held, theirs.dir().getFileName().toString(), fallback);
      var copied = copied(theirs, target);
      if (copied[0] > 0) {
        into.add(target);
      }
      added += copied[0];
      had += copied[1];
    }
    return merged(dir, added, into.size(), had);
  }

  /** The directories of the corpus {@code from}, but those of the properties not chosen. */
  private static List<CorpusFiles.Kept> chosen(Held held, Path from) {
    return CorpusFiles.read(from).stream()
        .filter(each -> !held.unchosen.contains(each.dir().getFileName().toString()))
        .toList();
  }

  /** The directory a corpus's directory {@code name} merges into. */
  private static Path target(Held held, String name, Path fallback) {
    return held.kept.stream()
        .map(owned -> owned.kept().dir())
        .filter(ours -> ours.getFileName().toString().equals(name))
        .findFirst()
        .orElseGet(() -> fallback.resolve(name));
  }

  /** What a merge says it did. */
  private static String merged(String dir, long added, long into, long had) {
    return "merged "
        + Text.thousands(added)
        + " new "
        + (added == 1 ? "input" : "inputs")
        + " from "
        + dir
        + " into "
        + Text.thousands(into)
        + " "
        + (into == 1 ? "property's corpus" : "properties' corpora")
        + "; "
        + Text.thousands(had)
        + " "
        + (had == 1 ? "was" : "were")
        + " kept already, by name.\n\n"
        + CACHE
        + "\n";
  }

  /**
   * Copies {@code kept}'s entries into {@code target}, with its description where {@code target}
   * has none: how many were new, and how many were there already.
   */
  private static long[] copied(CorpusFiles.Kept kept, Path target) {
    var description = kept.dir().resolve(CorpusFiles.DESCRIPTION);
    if (Files.isRegularFile(description)
        && !Files.isRegularFile(target.resolve(CorpusFiles.DESCRIPTION))) {
      copy(description, target.resolve(CorpusFiles.DESCRIPTION), target);
    }
    long added = 0;
    long had = 0;
    for (var entry : kept.entries()) {
      var name = entry.hash() + ".txt";
      var to = target.resolve(name);
      if (Files.isRegularFile(to)) {
        had++;
      } else {
        copy(kept.dir().resolve(name), to, target);
        added++;
      }
    }
    return new long[] {added, had};
  }

  private static void copy(Path from, Path to, Path dir) {
    try {
      io.proptastic.core.ProjectFolder.createDirectories(dir);
      Files.copy(from, to);
    } catch (IOException e) {
      throw Failure.Code.DISK.with("couldn't write " + to + ": " + e.getMessage());
    }
  }

  /**
   * Drops the orphans, the stale entries that don't decode, those outside the cover, and those past
   * the cap, saying each.
   */
  private String prune(Plan plan) {
    var held = plan.held;
    var said = new ArrayList<String>();
    for (var orphan : held.orphans) {
      deleted(orphan.dir());
    }
    if (!held.orphans.isEmpty()) {
      var names = held.orphans.stream().map(Corpus::keyOf).toList();
      said.add(
          "dropped "
              + Text.counted(held.orphans.size(), "orphan", "orphans")
              + ": "
              + Text.listed(names));
    }
    var staled = plan.stale();
    said.add(rekeyed(held, staled));
    var covers = new TreeMap<Path, Set<String>>();
    said.addAll(covered(held, covers));
    said.add(capped(held, covers));
    var lines = new StringBuilder();
    said.forEach(line -> lines.append(line).append(".\n"));
    return lines + "\n" + CACHE + ". A prune has no undo.\n";
  }

  /** The stale entries, once the build re-keyed those that still decode: the rest dropped. */
  private static String rekeyed(Held held, List<Module.Known> staled) {
    if (staled.isEmpty()) {
      return "no entry was stale";
    }
    int kept = 0;
    int dropped = 0;
    for (int index = 0; index < held.kept.size(); index++) {
      var owned = held.kept.get(index);
      var domains = owned.known().property().domains();
      int before = stale(owned.kept().entries(), domains);
      if (before > 0) {
        var read = CorpusFiles.kept(owned.kept().dir());
        var fingerprint = CorpusFiles.fingerprint(domains);
        var still = read.entries().stream().filter(entry -> entry.staleUnder(fingerprint)).toList();
        held.kept.set(index, new Owned(owned.known(), owned.root(), removed(read, still)));
        dropped += still.size();
        kept += before - still.size();
      }
    }
    return "of the stale entries, "
        + (kept == 1 ? "1 still decodes and was" : Text.thousands(kept) + " still decode and were")
        + " re-keyed; "
        + (dropped == 1 ? "1 didn't, and was" : Text.thousands(dropped) + " didn't, and were")
        + " dropped";
  }

  /** {@code kept} without {@code gone}, whose files are deleted. */
  private static CorpusFiles.Kept removed(CorpusFiles.Kept kept, List<CorpusFiles.Entry> gone) {
    var hashes = new TreeSet<String>();
    for (var entry : gone) {
      var file = kept.dir().resolve(entry.hash() + ".txt");
      try {
        Files.delete(file);
      } catch (IOException e) {
        throw Failure.Code.DISK.with("couldn't delete " + file + ": " + e.getMessage());
      }
      hashes.add(entry.hash());
    }
    var left = kept.entries().stream().filter(entry -> !hashes.contains(entry.hash())).toList();
    return new CorpusFiles.Kept(kept.dir(), kept.property(), left);
  }

  private static void deleted(Path dir) {
    try (Stream<Path> files = Files.walk(dir)) {
      for (var file : files.sorted(Comparator.reverseOrder()).toList()) {
        Files.delete(file);
      }
    } catch (IOException e) {
      throw Failure.Code.DISK.with("couldn't delete " + dir + ": " + e.getMessage());
    }
  }

  /**
   * mutastic's record, {@code PROPTASTIC_CORPUS_MATRIX}: a line an entry and mutant, tab-separated,
   * the key, the entry's hash, the mutant, then {@code caught}, {@code passed} or {@code
   * discarded}. By key, each entry measured and what it caught.
   */
  static Map<String, Map<String, Set<String>>> matrix(String text) {
    var read = new TreeMap<String, Map<String, Set<String>>>(JsonOut.BY_CODE_POINT);
    for (var line : text.lines().toList()) {
      var fields = line.split("\t", -1);
      if (fields.length < 4) {
        continue;
      }
      var caught =
          read.computeIfAbsent(fields[0], key -> new TreeMap<>(JsonOut.BY_CODE_POINT))
              .computeIfAbsent(fields[1], hash -> new TreeSet<>(JsonOut.BY_CODE_POINT));
      if (fields[3].equals("caught")) {
        caught.add(fields[2]);
      }
    }
    return read;
  }

  /**
   * The cover (decision 173): each property's entries that mutastic measured and that the cover
   * doesn't need are dropped; one it never measured is kept, as nothing says what it catches. An
   * entry the record names that the corpus no longer has is left out of the search.
   */
  private List<String> covered(Held held, Map<Path, Set<String>> covers) {
    var file = environment.get("PROPTASTIC_CORPUS_MATRIX");
    if (file == null) {
      return List.of(
          "no minimal cover: it needs a mutastic run that records which entry caught which"
              + " mutant, with PROPTASTIC_CORPUS_MATRIX naming the file, then this prune with it"
              + " set");
    }
    var measured = matrix(matrixText(file));
    var said = new CoverSaid();
    for (int index = 0; index < held.kept.size(); index++) {
      var key = held.kept.get(index).known().property().key();
      var recorded = measured.get(key);
      if (recorded != null) {
        var caught = present(held.kept.get(index).kept(), recorded);
        var cover = Cover.of(caught);
        said.dropped += uncovered(held, index, caught, cover.kept());
        said.add(key, cover);
        covers.put(held.kept.get(index).kept().dir(), cover.kept());
      }
    }
    return said.lines(file);
  }

  /** Of {@code recorded}, the entries {@code kept} still has. */
  private static Map<String, Set<String>> present(
      CorpusFiles.Kept kept, Map<String, Set<String>> recorded) {
    var present = new TreeMap<String, Set<String>>(JsonOut.BY_CODE_POINT);
    for (var entry : kept.entries()) {
      var caught = recorded.get(entry.hash());
      if (caught != null) {
        present.put(entry.hash(), caught);
      }
    }
    return present;
  }

  /** What the covers kept and dropped, and where one isn't the fewest or misses a mutant. */
  static final class CoverSaid {
    long kept;
    long dropped;

    /** For each property whose cover isn't the fewest or misses a mutant, the line saying so. */
    final List<String> caveats = new ArrayList<>();

    void add(String key, Cover cover) {
      kept += cover.kept().size();
      var steps = Text.thousands(Cover.STEPS);
      if (!cover.missed().isEmpty()) {
        var why =
            cover.searched()
                ? "no " + CAP + " inputs catch every mutant any entry caught"
                : "the search for a cover stopped after " + steps + " steps";
        caveats.add(key + ": " + why + ", so the " + CAP + " kept, " + missed(cover));
      } else if (!cover.searched()) {
        caveats.add(
            key
                + ": the search for the fewest stopped after "
                + steps
                + " steps, so its "
                + inputs(cover.kept().size())
                + " catch every mutant any entry caught but may not be the fewest");
      }
    }

    /** What the kept entries of {@code cover} miss. */
    private static String missed(Cover cover) {
      return "picked greedily, miss "
          + Text.counted(cover.missed().size(), "mutant", "mutants")
          + ": "
          + Text.listed(List.copyOf(cover.missed()));
    }

    List<String> lines(String file) {
      var lines = new ArrayList<String>();
      var dropped = Text.thousands(this.dropped) + " dropped";
      if (caveats.isEmpty()) {
        lines.add(
            "the minimal cover from "
                + file
                + " keeps "
                + inputs(kept)
                + " that "
                + (kept == 1 ? "catches" : "catch")
                + " every mutant any entry caught; "
                + dropped);
      } else {
        lines.add("the cover from " + file + " keeps " + inputs(kept) + "; " + dropped);
      }
      lines.addAll(caveats);
      return lines;
    }
  }

  /**
   * Drops the entries of {@code held}'s property {@code index} that mutastic measured, as {@code
   * caught} says, and that {@code cover} doesn't need: how many.
   */
  private static int uncovered(
      Held held, int index, Map<String, Set<String>> caught, Set<String> cover) {
    var owned = held.kept.get(index);
    var gone =
        owned.kept().entries().stream()
            .filter(entry -> caught.containsKey(entry.hash()) && !cover.contains(entry.hash()))
            .toList();
    held.kept.set(index, new Owned(owned.known(), owned.root(), removed(owned.kept(), gone)));
    return gone.size();
  }

  /** mutastic's record, {@code file} from where the command was typed. */
  private String matrixText(String file) {
    try {
      return Files.readString(cwd.resolve(file));
    } catch (IOException e) {
      throw Failure.Code.DISK.with(
          "couldn't read PROPTASTIC_CORPUS_MATRIX, "
              + file
              + ": "
              + e.getMessage()
              + ". It names the file a mutastic run records which entry caught which mutant in."
              + " To prune without the cover:\n  unset PROPTASTIC_CORPUS_MATRIX");
    }
  }

  /** Each property held to {@link #CAP} entries: the cover's, then the smallest. */
  private static String capped(Held held, Map<Path, Set<String>> covers) {
    long dropped = 0;
    for (int index = 0; index < held.kept.size(); index++) {
      var owned = held.kept.get(index);
      var entries = new ArrayList<>(owned.kept().entries());
      if (entries.size() <= CAP) {
        continue;
      }
      var cover = covers.getOrDefault(owned.kept().dir(), Set.of());
      entries.sort(Comparator.comparing(entry -> !cover.contains(entry.hash())));
      var gone = entries.subList(CAP, entries.size());
      var left = removed(owned.kept(), List.copyOf(gone));
      held.kept.set(index, new Owned(owned.known(), owned.root(), left));
      dropped += gone.size();
    }
    return "each property holds at most "
        + CAP
        + "; "
        + Text.thousands(dropped)
        + " past it dropped";
  }
}
