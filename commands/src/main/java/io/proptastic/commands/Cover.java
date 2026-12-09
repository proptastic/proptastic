package io.proptastic.commands;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;

/**
 * The cover a prune keeps of a property's measured entries (decisions 58 and 173), as
 * proptastic-rs's {@code corpus/cover.rs} finds it: the fewest that still catch every mutant any of
 * them caught, found by a search, not greedily. Of the covers that size it keeps the one whose
 * names come first in order, so a corpus always keeps the same entries.
 *
 * <p>The search tries one entry, then two, and so on up to {@link Corpus#CAP}, each size's choices
 * in the entries' order, so the first cover it finds is the fewest. It takes at most {@link #STEPS}
 * steps; past them, or when no {@link Corpus#CAP} entries catch every mutant, it falls back to
 * picking greedily and says so: a cover is called the fewest only when the search showed it.
 *
 * @param kept the entries kept, at most {@link Corpus#CAP}
 * @param missed the mutants some entry caught that no kept one catches: empty unless no {@link
 *     Corpus#CAP} entries catch them all, or the search stopped before it found that many that do
 * @param searched whether the search ran to its end: {@code kept} is then the fewest entries that
 *     catch every mutant, or {@code missed} is what no {@link Corpus#CAP} entries catch together
 * @param steps the steps the search took
 */
record Cover(Set<String> kept, Set<String> missed, boolean searched, long steps) {
  /**
   * How many steps the search for the fewest takes before it stops: a step is one choice of entries
   * looked at. A measured cover has needed at most 3 entries, which takes a few hundred.
   */
  static final long STEPS = 1_000_000;

  /** The cover of {@code caught}, searched for at most {@link #STEPS} steps. */
  static Cover of(Map<String, Set<String>> caught) {
    return within(caught, STEPS);
  }

  /** The cover of {@code caught}, searched for at most {@code most} steps. */
  static Cover within(Map<String, Set<String>> caught, long most) {
    var sets = new Sets(caught);
    var search = new Search(sets, most);
    boolean searched = true;
    for (int size = 0; size <= Math.min(Corpus.CAP, sets.names.size()); size++) {
      var picked = search.first(size);
      if (search.stopped) {
        searched = false;
        break;
      }
      if (picked != null) {
        return sets.cover(picked, true, search.steps);
      }
    }
    var picked = sets.greedy();
    if (picked.size() > Corpus.CAP) {
      picked = new ArrayList<>(picked.subList(0, Corpus.CAP));
    } else {
      sets.needed(picked);
    }
    return sets.cover(picked, searched, search.steps);
  }

  /** Each measured entry that caught a mutant, in order, with what it caught as bits. */
  private static final class Sets {
    final List<String> names = new ArrayList<>();
    final List<String> mutants;
    final List<BitSet> caught = new ArrayList<>();

    /** For each mutant, the last entry that caught it. */
    final int[] last;

    Sets(Map<String, Set<String>> measured) {
      var every = new TreeSet<String>(JsonOut.BY_CODE_POINT);
      measured.values().forEach(every::addAll);
      mutants = List.copyOf(every);
      last = new int[mutants.size()];
      var inOrder = new TreeMap<String, Set<String>>(JsonOut.BY_CODE_POINT);
      inOrder.putAll(measured);
      for (var entry : inOrder.entrySet()) {
        var bits = new BitSet();
        for (var mutant : entry.getValue()) {
          int at = Collections.binarySearch(mutants, mutant, JsonOut.BY_CODE_POINT);
          bits.set(at);
          last[at] = names.size();
        }
        if (!bits.isEmpty()) {
          names.add(entry.getKey());
          caught.add(bits);
        }
      }
    }

    /** Every mutant, as bits. */
    BitSet every() {
      var bits = new BitSet();
      bits.set(0, mutants.size());
      return bits;
    }

    /** The mutants {@code picked} leaves uncaught. */
    BitSet left(List<Integer> picked) {
      var left = every();
      picked.forEach(at -> left.andNot(caught.get(at)));
      return left;
    }

    /**
     * Greedily, every entry needed: the one that catches the most not yet caught, the first in
     * order on a tie, until every mutant is caught.
     */
    List<Integer> greedy() {
      var left = every();
      var picked = new ArrayList<Integer>();
      while (!left.isEmpty()) {
        int best = 0;
        int most = 0;
        for (int at = 0; at < names.size(); at++) {
          int count = within(caught.get(at), left);
          if (count > most) {
            most = count;
            best = at;
          }
        }
        left.andNot(caught.get(best));
        picked.add(best);
      }
      return picked;
    }

    /** Drops from {@code picked} each entry the others catch every mutant of, the last first. */
    void needed(List<Integer> picked) {
      for (int at = picked.size() - 1; at >= 0; at--) {
        var others = new ArrayList<>(picked);
        others.remove(/* index */ at);
        if (left(others).isEmpty()) {
          picked.remove(/* index */ at);
        }
      }
    }

    Cover cover(List<Integer> picked, boolean searched, long steps) {
      var kept = new TreeSet<String>(JsonOut.BY_CODE_POINT);
      picked.forEach(at -> kept.add(names.get(at)));
      var missed = new TreeSet<String>(JsonOut.BY_CODE_POINT);
      var left = left(picked);
      left.stream().forEach(at -> missed.add(mutants.get(at)));
      return new Cover(kept, missed, searched, steps);
    }
  }

  /** How many of {@code bits} are in {@code other}. */
  private static int within(BitSet bits, BitSet other) {
    var both = (BitSet) bits.clone();
    both.and(other);
    return both.cardinality();
  }

  /** A search for the first entries of a size, in order, that catch every mutant. */
  private static final class Search {
    final Sets sets;
    final long most;
    long steps;
    boolean stopped;

    Search(Sets sets, long most) {
      this.sets = sets;
      this.most = most;
    }

    /**
     * The first cover of {@code size} entries, or null if there is none or the search stopped:
     * every smaller size has none.
     */
    @Nullable List<Integer> first(int size) {
      var picked = new ArrayList<Integer>();
      return from(0, size, sets.every(), picked) ? picked : null;
    }

    /**
     * Whether {@code slots} more entries from {@code start} on catch {@code left}, adding them to
     * {@code picked}. An entry that catches none of {@code left} is passed over: no smaller cover
     * exists, so none of this size has an entry it doesn't need. And the mutant whose last catcher
     * comes first must be caught by the next entry or one before that catcher.
     */
    boolean from(int start, int slots, BitSet left, List<Integer> picked) {
      if (steps == most) {
        stopped = true;
        return false;
      }
      steps++;
      if (left.isEmpty()) {
        return true;
      }
      int limit = left.stream().map(at -> sets.last[at]).min().orElse(0);
      if (slots == 0 || limit < start) {
        return false;
      }
      for (int at = start; at <= limit && !stopped; at++) {
        if (tried(at, slots, left, picked)) {
          return true;
        }
      }
      return false;
    }

    /** Whether entry {@code at}, then {@code slots} less one more after it, catch {@code left}. */
    private boolean tried(int at, int slots, BitSet left, List<Integer> picked) {
      var catches = sets.caught.get(at);
      if (!catches.intersects(left)) {
        return false;
      }
      var rest = (BitSet) left.clone();
      rest.andNot(catches);
      picked.add(at);
      if (from(at + 1, slots - 1, rest, picked)) {
        return true;
      }
      picked.remove(/* index */ picked.size() - 1);
      return false;
    }
  }
}
