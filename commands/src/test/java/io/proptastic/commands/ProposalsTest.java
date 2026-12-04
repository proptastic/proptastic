package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** proptastic-rs's proposals tests: read leniently, written as decision 68 says, word for word. */
class ProposalsTest {
  private static final String TWO =
      """
      # Examples proposed and waiting for a person.
      proposals:
        - id: c4f1a2b9e
          property: 'com.example.SortTest#sortKeepsSize()'
          at: 'com/example/SortTest.java:14'
          code: 'forAll(lists(integers()))'
          pin: '.example(List.of(0, 0))'
          counterexample: "push(1)\\npop() = 1"
          found: run
          when: '2026-12-02T21:24:13.120Z'
          seed: '0x4ccaeb5ee21ede08'
          reason: 'it''s the empty list after a remove'
        - id: c00000001
          property: A#b()
          reason: "a \\"quote\\" and a \\\\"
          later: kept for a later proptastic
      """;

  @Test
  void proposalsAreReadWithAllTheyCarry() {
    var proposals = Proposals.parse(TWO);
    assertThat(proposals).hasSize(2);
    var first = proposals.get(0);
    assertThat(first.property()).isEqualTo("com.example.SortTest#sortKeepsSize()");
    assertThat(first.at()).contains(new Manifest.At("com/example/SortTest.java", 14));
    assertThat(first.counterexample()).isEqualTo("push(1)\npop() = 1");
    assertThat(first.reason()).isEqualTo("it's the empty list after a remove");
    assertThat(first.found()).isEqualTo("run");
    assertThat(proposals.get(1).at()).isEmpty();
    assertThat(proposals.get(1).reason()).isEqualTo("a \"quote\" and a \\");
    assertThat(Proposals.parse("proposals:\n")).isEmpty();
  }

  @Test
  void whatCantBeReadIsSaidWithItsLine() {
    assertThatThrownBy(
            () -> Proposals.parse("proposals:\n  - id: c00000001\n    property: A#b()\n"))
        .hasMessage(
            "line 2: the proposal has no reason: every proposal needs an id, a property and a"
                + " reason");
    assertThatThrownBy(() -> Proposals.parse("proposals:\n  - id c00000001\n"))
        .hasMessage(
            "line 2: can't read `id c00000001`; each line is a `key: value`, as `reason: 'why'`");
    assertThatThrownBy(() -> Proposals.parse("  - id: 'c0\n"))
        .hasMessage("line 1: `'c0` has no closing quote");
    assertThatThrownBy(() -> Proposals.parse("  - id: \"\\q\"\n"))
        .hasMessage("line 1: `\\q` isn't an escape proptastic reads");
    assertThatThrownBy(
            () -> Proposals.parse("  - id: c\n    property: p\n    reason: r\n    at: here\n"))
        .hasMessage(
            "line 1: `at: here` isn't a file and a line, as `com/example/SortTest.java:14`");
    assertThatThrownBy(
            () -> Proposals.parse("  - id: c\n    property: p\n    reason: r\n    at: ':3'\n"))
        .hasMessageContaining("at: :3");
    assertThatThrownBy(
            () -> Proposals.parse("  - id: c\n    property: p\n    reason: r\n    at: 'a:0'\n"))
        .hasMessageContaining("a:0");
    assertThatThrownBy(() -> Proposals.parse("  - id: \"tab\\\"\n"))
        .hasMessage("line 1: `\\` isn't an escape proptastic reads");
  }

  private static Proposals.Proposal sorted() {
    return new Proposals.Proposal(
        "c4f1a2b9e",
        "com.example.SortTest#sortKeepsSize()",
        Optional.of(new Manifest.At("com/example/SortTest.java", 14)),
        "forAll(lists(integers()))",
        ".example(List.of(0, 0))",
        "xs = [0, 0]",
        "run",
        "2026-12-02T21:24:13.120Z",
        "0x4ccaeb5ee21ede08",
        "it's the empty list after a remove");
  }

  @Test
  void proposalsAreWrittenInTheSchemasOrderAndQuoting() {
    var lineBroken =
        new Proposals.Proposal(
            "c00000001",
            "A#b()",
            Optional.empty(),
            "",
            ".example(List.of(0, 0))",
            "push(1)\npop() = \"1\"\t\\\r",
            "fuzz",
            "2026-12-02T21:24:13.120Z",
            "0x4ccaeb5ee21ede08",
            "it's the empty list after a remove");
    var text = Proposals.text(List.of(sorted(), lineBroken));
    assertThat(text)
        .isEqualTo(
            Proposals.HEADER
                + "\n"
                + """
                proposals:
                  - id: c4f1a2b9e
                    property: 'com.example.SortTest#sortKeepsSize()'
                    at: 'com/example/SortTest.java:14'
                    code: 'forAll(lists(integers()))'
                    pin: '.example(List.of(0, 0))'
                    counterexample: 'xs = [0, 0]'
                    found: run
                    when: '2026-12-02T21:24:13.120Z'
                    seed: '0x4ccaeb5ee21ede08'
                    reason: 'it''s the empty list after a remove'
                  - id: c00000001
                    property: 'A#b()'
                    pin: '.example(List.of(0, 0))'
                    counterexample: "push(1)\\npop() = \\"1\\"\\t\\\\\\r"
                    found: fuzz
                    when: '2026-12-02T21:24:13.120Z'
                    seed: '0x4ccaeb5ee21ede08'
                    reason: 'it''s the empty list after a remove'
                """);
    assertThat(Proposals.parse(text)).containsExactly(sorted(), lineBroken);
  }

  @Test
  void aQuoteIsAQuotedScalarsOnlyAtBothEnds() {
    assertThat(Proposals.parse("- id: ''\n  property: \"\"\n  reason: a'\n  pin: a\"\n"))
        .singleElement()
        .satisfies(
            proposal -> {
              assertThat(proposal.id()).isEmpty();
              assertThat(proposal.property()).isEmpty();
              assertThat(proposal.reason()).isEqualTo("a'");
              assertThat(proposal.pin()).isEqualTo("a\"");
            });
    assertThatThrownBy(() -> Proposals.parse("- id: '\n"))
        .hasMessage("line 1: `'` has no closing quote");
    assertThatThrownBy(() -> Proposals.parse("- id: \"\n"))
        .hasMessage("line 1: `\"` has no closing quote");
    assertThatThrownBy(() -> Proposals.parse("- id: \"a\n"))
        .hasMessage("line 1: `\"a` has no closing quote");
  }

  @Test
  void aTabIsAnEscapeAndNoFileIsNoProposals(@TempDir Path dir) throws Exception {
    assertThat(Proposals.parse("- id: c\n  property: p\n  reason: \"a\\tb\"\n").get(0).reason())
        .isEqualTo("a\tb");
    assertThat(Proposals.read(dir)).isEmpty();
    Files.createDirectories(dir.resolve(".proptastic"));
    Files.writeString(dir.resolve(Proposals.FILE), "- id\n");
    assertThatThrownBy(() -> Proposals.read(dir))
        .hasMessageStartingWith("couldn't read " + dir.resolve(Proposals.FILE) + ": line 1: ");
  }

  @Test
  void writingNoneDeletesTheFile(@TempDir Path dir) {
    Proposals.write(dir, List.of(sorted()));
    assertThat(Proposals.read(dir)).containsExactly(sorted());
    assertThat(dir.resolve(".proptastic/.gitignore")).exists();
    Proposals.write(dir, List.of());
    assertThat(dir.resolve(Proposals.FILE)).doesNotExist();
  }
}
