package io.proptastic.commands;

import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.integers;
import static io.proptastic.Proptastic.lists;
import static io.proptastic.bounds.Bounds.atMost;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The cover a prune keeps, as proptastic-rs's {@code corpus/cover/tests.rs} holds it. */
class CoverTest {
  private static Map<String, Set<String>> caught(Object... rows) {
    var caught = new TreeMap<String, Set<String>>();
    for (int at = 0; at < rows.length; at += 2) {
      caught.put((String) rows[at], new TreeSet<>(List.of((String[]) rows[at + 1])));
    }
    return caught;
  }

  /** Entries {@code e00}, {@code e01}, …, each catching only its own mutant. */
  private static Map<String, Set<String>> apart(int count) {
    var caught = new TreeMap<String, Set<String>>();
    for (int at = 0; at < count; at++) {
      caught.put("e" + twoDigits(at), new TreeSet<>(Set.of("m" + twoDigits(at))));
    }
    return caught;
  }

  private static String twoDigits(int at) {
    return (at < 10 ? "0" : "") + at;
  }

  /** The decision's own case: the entry that catches the most isn't in the fewest. */
  private static Map<String, Set<String>> widestFirst() {
    return caught(
        "a", new String[] {"1", "2", "3", "4"},
        "b", new String[] {"1", "2", "5"},
        "c", new String[] {"3", "4", "6"});
  }

  @Test
  void theCoverIsTheFewestEntriesNotTheWidestFirst() {
    var cover = Cover.of(widestFirst());
    assertThat(cover.kept()).containsExactly("b", "c");
    assertThat(cover.missed()).isEmpty();
    assertThat(cover.searched()).isTrue();
    assertThat(cover.steps()).isEqualTo(9);
  }

  @Test
  void ofTheFewestTheFirstInOrderIsKept() {
    var measured =
        caught(
            "a", new String[] {"m1"},
            "b", new String[] {"m1", "m2"},
            "c", new String[] {"m2", "m3"},
            "d", new String[] {});
    var cover = Cover.of(measured);
    assertThat(cover.kept()).containsExactly("a", "c");
    assertThat(cover.steps()).isEqualTo(8);
    assertThat(Cover.of(caught("b", new String[] {"m1"}, "a", new String[] {"m1"})).kept())
        .containsExactly("a");
    var twins =
        caught(
            "d", new String[] {"m1", "m2"},
            "c", new String[] {"m2", "m1"},
            "e", new String[] {"m1"});
    assertThat(Cover.of(twins).kept()).containsExactly("c");
  }

  @Test
  void nothingCaughtKeepsNothing() {
    var none = Cover.of(Map.of());
    assertThat(none.kept()).isEmpty();
    assertThat(none.missed()).isEmpty();
    assertThat(none.searched()).isTrue();
    assertThat(none.steps()).isEqualTo(1);
    var blank = Cover.of(caught("a", new String[] {}, "b", new String[] {}));
    assertThat(blank.kept()).isEmpty();
    assertThat(blank.searched()).isTrue();
  }

  @Test
  void aCoverOfTheCapIsKeptWhole() {
    var cover = Cover.of(apart(Corpus.CAP));
    assertThat(cover.kept()).hasSize(Corpus.CAP);
    assertThat(cover.missed()).isEmpty();
    assertThat(cover.searched()).isTrue();
    assertThat(cover.steps()).isEqualTo(153);
  }

  @Test
  void pastTheCapItKeepsTheGreedyFirstAndNamesWhatTheyMiss() {
    var measured = apart(Corpus.CAP + 1);
    measured.put("e99", Set.of("m00"));
    var cover = Cover.of(measured);
    assertThat(cover.kept()).hasSize(Corpus.CAP).contains("e00").doesNotContain("e16");
    assertThat(cover.missed()).containsExactly("m16");
    assertThat(cover.searched()).isTrue();
    assertThat(cover.steps()).isEqualTo(289);
  }

  @Test
  void aSearchThatStopsKeepsACoverWithNoEntryItDoesNotNeed() {
    var stopped = Cover.within(widestFirst(), 3);
    assertThat(stopped.kept()).containsExactly("b", "c");
    assertThat(stopped.missed()).isEmpty();
    assertThat(stopped.searched()).isFalse();
    assertThat(stopped.steps()).isEqualTo(3);
    var wider =
        caught(
            "a", new String[] {"1", "2"},
            "b", new String[] {"2", "3"},
            "c", new String[] {"3"});
    var none = Cover.within(wider, 0);
    assertThat(none.kept()).containsExactly("a", "b");
    assertThat(none.searched()).isFalse();
    assertThat(none.steps()).isZero();
    assertThat(Cover.within(widestFirst(), 9).searched()).isTrue();
    assertThat(Cover.within(widestFirst(), 8).searched()).isFalse();
  }

  @Test
  void aSearchThatStopsPastTheCapSaysWhatItMisses() {
    var stopped = Cover.within(apart(Corpus.CAP + 1), 10);
    assertThat(stopped.kept()).hasSize(Corpus.CAP);
    assertThat(stopped.missed()).containsExactly("m16");
    assertThat(stopped.searched()).isFalse();
  }

  @Test
  void aPruneSaysWhenACoverIsNotTheFewestOrMissesAMutant() {
    var said = new Corpus.CoverSaid();
    said.add(
        "Sort#sorts()", Cover.of(caught("a", new String[] {"m1"}, "b", new String[] {"m1", "m2"})));
    said.dropped = 1;
    assertThat(said.lines("matrix.tsv"))
        .containsExactly(
            "the minimal cover from matrix.tsv keeps 1 input that catches every mutant any entry"
                + " caught; 1 dropped");
    said = new Corpus.CoverSaid();
    said.add(
        "Sort#sorts()",
        Cover.within(caught("a", new String[] {"m1"}, "b", new String[] {"m2"}), 0));
    var apart = apart(Corpus.CAP + 1);
    said.add("Merge#merges()", Cover.of(apart));
    said.add("Merge#again()", Cover.within(apart, 1));
    said.dropped = 1_000;
    assertThat(said.lines("matrix.tsv"))
        .containsExactly(
            "the cover from matrix.tsv keeps 34 inputs; 1,000 dropped",
            "Sort#sorts(): the search for the fewest stopped after 1,000,000 steps, so its 2"
                + " inputs catch every mutant any entry caught but may not be the fewest",
            "Merge#merges(): no 16 inputs catch every mutant any entry caught, so the 16 kept,"
                + " picked greedily, miss 1 mutant: m16",
            "Merge#again(): the search for a cover stopped after 1,000,000 steps, so the 16"
                + " kept, picked greedily, miss 1 mutant: m16");
    said = new Corpus.CoverSaid();
    said.add("Wide#wide()", Cover.of(apart(Corpus.CAP + 2)));
    assertThat(said.caveats.get(0)).endsWith("miss 2 mutants: m16 and m17");
  }

  /** Every set of entries, fewest first and then in order: the first that catches every mutant. */
  private static Set<String> bruteForce(Map<String, Set<String>> measured) {
    var names = new ArrayList<>(measured.keySet());
    var every = new TreeSet<String>();
    measured.values().forEach(every::addAll);
    Comparator<List<Integer>> fewestFirst = Comparator.comparingInt(List::size);
    Comparator<List<Integer>> inOrder =
        (ours, theirs) -> {
          for (int at = 0; at < ours.size(); at++) {
            int order = Integer.compare(ours.get(at), theirs.get(at));
            if (order != 0) {
              return order;
            }
          }
          return 0;
        };
    return IntStream.range(0, 1 << names.size())
        .mapToObj(
            bits ->
                IntStream.range(0, names.size())
                    .filter(at -> (bits & (1 << at)) != 0)
                    .boxed()
                    .toList())
        .sorted(fewestFirst.thenComparing(inOrder))
        .filter(
            subset -> {
              var caught = new TreeSet<String>();
              subset.forEach(at -> caught.addAll(measured.get(names.get(at))));
              return caught.equals(every);
            })
        .findFirst()
        .map(subset -> (Set<String>) new TreeSet<>(subset.stream().map(names::get).toList()))
        .orElse(Set.of());
  }

  @Test
  void theCoverIsWhatTryingEverySetOfEntriesFinds() {
    forAll(lists(integers().atLeast(0).atMost(63)).ofSize(atMost(8)))
        .id("corpus-cover-brute-force")
        .tries(500)
        .check(
            rows -> {
              var measured = new TreeMap<String, Set<String>>();
              for (int at = 0; at < rows.size(); at++) {
                int bits = rows.get(at);
                var mutants = new TreeSet<String>();
                IntStream.range(0, 6)
                    .filter(mutant -> (bits & (1 << mutant)) != 0)
                    .forEach(mutant -> mutants.add("m" + mutant));
                measured.put("e" + at, mutants);
              }
              var cover = Cover.of(measured);
              assertThat(cover.kept()).as(measured.toString()).isEqualTo(bruteForce(measured));
              assertThat(cover.missed()).isEmpty();
              assertThat(cover.searched()).isTrue();
            });
  }
}
