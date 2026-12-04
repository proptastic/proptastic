package io.proptastic.tla;

import io.proptastic.core.Plain;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Reads a next-state relation's tokens into {@link Next}, or says where it isn't that shape. A
 * bulleted {@code \/} list is read by its column, as TLA+ reads it: a token that starts a line at
 * or left of the list's column ends the list's item.
 */
final class NextParser {
  private static final int NO_LIMIT = -1;

  /** Words that start an expression, never an action. */
  private static final Set<String> KEYWORDS =
      Set.of(
          "IF",
          "THEN",
          "ELSE",
          "LET",
          "IN",
          "CASE",
          "OTHER",
          "UNCHANGED",
          "TRUE",
          "FALSE",
          "ENABLED",
          "CHOOSE",
          "EXCEPT",
          "DOMAIN",
          "SUBSET",
          "UNION");

  private final String source;
  private final List<Token> tokens;
  private int at;

  NextParser(String source, List<Token> tokens) {
    this.source = source;
    this.tokens = tokens;
  }

  /** The whole relation. */
  Next parse() {
    var next = disjunction(NO_LIMIT);
    if (at < tokens.size()) {
      throw unexpected();
    }
    return next;
  }

  private Next disjunction(int limit) {
    if (peekIs("\\/")) {
      return bullets(limit);
    }
    var choices = new ArrayList<Next>();
    choices.add(term(limit));
    while (peekIs("\\/") && !ends(limit)) {
      at++;
      choices.add(term(limit));
    }
    return choices.size() == 1 ? choices.get(0) : new Next.Or(choices);
  }

  /** {@code \/ A \/ B}, a bullet each, at the first bullet's column. */
  private Next bullets(int limit) {
    int column = tokens.get(at).column();
    var choices = new ArrayList<Next>();
    do {
      at++;
      choices.add(disjunction(column));
    } while (peekIs("\\/") && tokens.get(at).first() && tokens.get(at).column() == column);
    if (ends(limit) || at == tokens.size()) {
      return choices.size() == 1 ? choices.get(0) : new Next.Or(choices);
    }
    throw unexpected();
  }

  private Next term(int limit) {
    if (at == tokens.size() || ends(limit)) {
      throw new NotFollowable("Next ends where an action was expected");
    }
    var token = tokens.get(at);
    if (token.is("\\E")) {
      at++;
      var binders = until(":");
      return new Next.Exists(binders, disjunction(limit));
    }
    if (token.is("(")) {
      at++;
      var inside = disjunction(NO_LIMIT);
      expect(")");
      return inside;
    }
    if (token.identifier() && !KEYWORDS.contains(token.text())) {
      at++;
      return new Next.Action(token.text(), peekIs("(") ? arguments() : "");
    }
    throw unexpected();
  }

  /** The source up to {@code end} at depth zero, which is consumed. */
  private String until(String end) {
    int from = at;
    int depth = 0;
    while (at < tokens.size() && !(depth == 0 && tokens.get(at).is(end))) {
      depth += depth(tokens.get(at));
      at++;
    }
    if (from == at || at == tokens.size()) {
      throw unexpected();
    }
    var text = source.substring(tokens.get(from).start(), tokens.get(at - 1).end());
    at++;
    return text.replaceAll("\\s+", " ").strip();
  }

  /** {@code (o, p)}: what's inside the brackets. */
  private String arguments() {
    at++;
    if (peekIs(")")) {
      at++;
      return "";
    }
    return until(")");
  }

  private static int depth(Token token) {
    return switch (token.text()) {
      case "(", "[", "{", "<<" -> 1;
      case ")", "]", "}", ">>" -> -1;
      default -> 0;
    };
  }

  private void expect(String text) {
    if (!peekIs(text)) {
      throw unexpected();
    }
    at++;
  }

  private boolean peekIs(String text) {
    return at < tokens.size() && tokens.get(at).is(text);
  }

  /** Whether the next token ends an item of a list at column {@code limit}. */
  private boolean ends(int limit) {
    if (at == tokens.size() || tokens.get(at).is(")")) {
      return true;
    }
    var token = tokens.get(at);
    return limit != NO_LIMIT && token.first() && token.column() <= limit;
  }

  private NotFollowable unexpected() {
    if (at == tokens.size()) {
      return new NotFollowable("Next ends early");
    }
    var token = tokens.get(at);
    return new NotFollowable(
        Plain.format(
                "Next has `%s` at line %d, where it can have only actions joined by \\/, each perhaps",
                token.text(), token.line())
            + " under \\E");
  }
}
