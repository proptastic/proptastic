package io.proptastic.tla;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** TLA+ source as tokens, comments blanked out first so every column stays where it was. */
final class Tokens {
  private static final Pattern TOKEN =
      Pattern.compile(
          "(?<token>\\\\/|/\\\\|\\\\[A-Za-z]+|<<|>>|==|[A-Za-z_][A-Za-z0-9_]*|\\d+"
              + "|\"(?:[^\"\\\\]|\\\\.)*\"|\\S)");

  private static final Pattern LINE_COMMENT = Pattern.compile("\\\\\\*[^\\n]*");

  private static final Pattern BLOCK_COMMENT = Pattern.compile("\\(\\*.*?\\*\\)", Pattern.DOTALL);

  private Tokens() {}

  /** The source with each comment's characters, all but its line breaks, turned to spaces. */
  static String uncommented(String source) {
    var blocked = blank(BLOCK_COMMENT, source);
    return blank(LINE_COMMENT, blocked);
  }

  private static String blank(Pattern comment, String source) {
    var out = new StringBuilder(source);
    var found = comment.matcher(source);
    while (found.find()) {
      for (int i = found.start(); i < found.end(); i++) {
        if (out.charAt(i) != '\n') {
          out.setCharAt(i, ' ');
        }
      }
    }
    return out.toString();
  }

  /** Every token of {@code source}, which has no comments. */
  static List<Token> of(String source) {
    var tokens = new ArrayList<Token>();
    var found = TOKEN.matcher(source);
    int line = 1;
    int lineStart = 0;
    int lastLine = 0;
    int scanned = 0;
    while (found.find()) {
      for (int i = scanned; i < found.start(); i++) {
        if (source.charAt(i) == '\n') {
          line++;
          lineStart = i + 1;
        }
      }
      scanned = found.end();
      var text = found.group("token");
      tokens.add(
          new Token(
              text, found.start(), found.end(), line, found.start() - lineStart, line != lastLine));
      lastLine = line;
    }
    return tokens;
  }
}
