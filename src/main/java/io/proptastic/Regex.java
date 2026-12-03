package io.proptastic;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * A regular expression read into what {@link Matching} draws from: Java's syntax, for the parts a
 * value can be drawn for. Literals, {@code .}, character classes with ranges and negation, the
 * shorthands {@code \d \w \s} and their capitals, groups (plain, {@code (?:…)} and named),
 * alternation, and the quantifiers {@code * + ? {n} {n,} {n,m}}, greedy, lazy or possessive alike;
 * {@code ^} at the start and {@code $} at the end. Anything that constrains a match without drawing
 * a character (lookaround, back references, word boundaries, flags, class intersections, Unicode
 * properties) is refused, naming it, rather than drawn wrong.
 */
final class Regex {
  /** What a part of the expression draws: a character, a sequence, a choice or a repeat. */
  sealed interface Node permits Chars, Sequence, Either, Repeat {}

  /** One character from a set. */
  record Chars(CharSet set) implements Node {}

  /** Each part in turn. */
  record Sequence(List<Node> parts) implements Node {}

  /** One of the alternatives, the first the simplest. */
  record Either(List<Node> alternatives) implements Node {}

  /** {@code node} at least {@code min} times and at most {@code max}, or unbounded when -1. */
  record Repeat(Node node, int min, int max) implements Node {}

  private final String text;
  private int at;

  private Regex(String text) {
    this.text = text;
  }

  /** {@code regex} read, or refused: Java's own message for one it can't compile. */
  static Node parse(String regex) {
    try {
      Pattern.compile(regex);
    } catch (PatternSyntaxException e) {
      throw new IllegalArgumentException(
          "matching() needs a regular expression: " + e.getMessage());
    }
    var parser = new Regex(regex);
    if (parser.peekIs('^')) {
      parser.at++;
    }
    var node = parser.alternatives();
    if (parser.at < regex.length()) {
      throw parser.refuse("an unmatched )");
    }
    return node;
  }

  private Node alternatives() {
    var alternatives = new ArrayList<Node>();
    alternatives.add(sequence());
    while (peekIs('|')) {
      at++;
      alternatives.add(sequence());
    }
    return alternatives.size() == 1 ? alternatives.get(0) : new Either(List.copyOf(alternatives));
  }

  private Node sequence() {
    var parts = new ArrayList<Node>();
    while (at < text.length() && !peekIs('|') && !peekIs(')')) {
      if (peekIs('$') && at == text.length() - 1) {
        at++;
        break;
      }
      parts.add(quantified(atom()));
    }
    return parts.size() == 1 ? parts.get(0) : new Sequence(List.copyOf(parts));
  }

  private Node atom() {
    int point = text.codePointAt(at);
    at += Character.charCount(point);
    return switch (point) {
      case '(' -> group();
      case '[' -> new Chars(nonEmpty(characterClass()));
      case '.' -> new Chars(CharSet.ANY_BUT_LINE_ENDS);
      case '\\' -> new Chars(Escapes.outside(this));
      case '^', '$' -> throw refuse("an anchor inside the expression");
      default -> new Chars(CharSet.of(point));
    };
  }

  private Node group() {
    if (peekIs('?')) {
      groupPrefix();
    }
    var inside = alternatives();
    if (!peekIs(')')) {
      throw refuse("an unclosed group");
    }
    at++;
    return inside;
  }

  /** Skips {@code ?:} and {@code ?<name>}; refuses lookaround and flags. */
  private void groupPrefix() {
    at++;
    if (peekIs(':')) {
      at++;
      return;
    }
    boolean named =
        peekIs('<')
            && at + 1 < text.length()
            && text.charAt(at + 1) != '='
            && text.charAt(at + 1) != '!';
    if (!named) {
      throw refuse("a lookaround or a flag, (?" + rest(2));
    }
    at = text.indexOf('>', at) + 1;
  }

  /** {@code node} under the quantifier after it, if there is one. */
  private Node quantified(Node node) {
    int[] bounds = Quantifiers.read(this);
    if (bounds.length == 0) {
      return node;
    }
    if (peekIs('?') || peekIs('+')) {
      at++;
    }
    if (Quantifiers.read(this).length > 0) {
      // Java reads a{2}{3} as a{2}, ignoring the second: say so rather than guess.
      throw refuse("a quantifier on a quantifier");
    }
    return new Repeat(node, bounds[0], bounds[1]);
  }

  private CharSet nonEmpty(CharSet set) {
    if (set.size() == 0) {
      throw refuse("a class that holds no character");
    }
    return set;
  }

  private CharSet characterClass() {
    boolean negated = peekIs('^');
    if (negated) {
      at++;
    }
    var set = CharSet.NONE;
    boolean first = true;
    while (!peekIs(']') || first) {
      if (at >= text.length()) {
        throw refuse("an unclosed character class");
      }
      set = set.union(classItem());
      first = false;
    }
    at++;
    return negated ? set.complement() : set;
  }

  private CharSet classItem() {
    if (text.startsWith("&&", at) || peekIs('[')) {
      throw refuse("a class inside a class, " + rest(2));
    }
    int from = classPoint();
    if (from < 0) {
      return CharSet.shorthand(-from);
    }
    if (peekIs('-') && at + 1 < text.length() && text.charAt(at + 1) != ']') {
      at++;
      int to = classPoint();
      if (to < 0) {
        throw refuse("a range ending in a shorthand");
      }
      return CharSet.range(from, to);
    }
    return CharSet.of(from);
  }

  /** A class's next character, or a shorthand's letter negated: {@code \d} is {@code -'d'}. */
  private int classPoint() {
    int point = text.codePointAt(at);
    at += Character.charCount(point);
    return point == '\\' ? Escapes.inside(this) : point;
  }

  boolean peekIs(char wanted) {
    return at < text.length() && text.charAt(at) == wanted;
  }

  int next() {
    int point = text.codePointAt(at);
    at += Character.charCount(point);
    return point;
  }

  int position() {
    return at;
  }

  void moveTo(int position) {
    at = position;
  }

  String text() {
    return text;
  }

  /** Up to {@code length} characters from where the reader is, or from what it just read. */
  String rest(int length) {
    return text.substring(at, Math.min(text.length(), at + length));
  }

  IllegalArgumentException refuse(String what) {
    return new IllegalArgumentException(
        "matching() can't draw " + what + ", at " + at + " in " + text);
  }
}
