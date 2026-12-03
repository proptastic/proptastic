- **Strings a regular expression matches: `strings().matching("[A-Z]{3}-\\d{4}")`.** For a format
  of your own: each alternative is as likely as another, a repeat is its least and about 7 more,
  and each character is as likely as another its class holds, so a counterexample shrinks to the
  first alternative, the fewest repeats and the plainest characters, `"AAA-0000"`. Lookaround, back
  references, boundaries and flags limit a match without drawing a character, so they're refused,
  named. Every draw is checked with `java.util.regex` (decision 42).
