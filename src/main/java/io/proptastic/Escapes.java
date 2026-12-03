package io.proptastic;

/**
 * What a backslash in a regular expression stands for, read after the backslash: a character, or a
 * shorthand's set. Anything else that starts with a backslash (a back reference, a boundary, a
 * Unicode property, a quote) is refused, as it doesn't draw one character.
 */
final class Escapes {
  private static final String SHORTHANDS = "dDwWsS";

  private Escapes() {}

  /** Outside a class: the set the escape stands for. */
  static CharSet outside(Regex regex) {
    int point = inside(regex);
    return point < 0 ? CharSet.shorthand(-point) : CharSet.of(point);
  }

  /** Inside a class or out: the character, or a shorthand's letter negated, {@code \d} as -'d'. */
  static int inside(Regex regex) {
    int letter = regex.next();
    if (SHORTHANDS.indexOf(letter) >= 0) {
      return -letter;
    }
    int control = control(letter);
    if (control >= 0) {
      return control;
    }
    return switch (letter) {
      case 'x' -> hex(regex);
      case 'u' -> fixed(regex, 4);
      case '0' -> octal(regex);
      default -> literal(regex, letter);
    };
  }

  private static int control(int letter) {
    return switch (letter) {
      case 't' -> '\t';
      case 'n' -> '\n';
      case 'r' -> '\r';
      case 'f' -> '\f';
      case 'a' -> 0x07;
      case 'e' -> 0x1B;
      default -> -1;
    };
  }

  /** An escaped character that isn't a letter or digit stands for itself, {@code \.} for a dot. */
  private static int literal(Regex regex, int letter) {
    if (Character.isLetterOrDigit(letter)) {
      throw regex.refuse("\\" + Character.toString(letter));
    }
    return letter;
  }

  /** {@code \xhh} or {@code \x{h…h}}. */
  private static int hex(Regex regex) {
    if (!regex.peekIs('{')) {
      return fixed(regex, 2);
    }
    int close = regex.text().indexOf('}', regex.position());
    int point = Integer.parseInt(regex.text().substring(regex.position() + 1, close), 16);
    regex.moveTo(close + 1);
    return point;
  }

  private static int fixed(Regex regex, int digits) {
    int start = regex.position();
    regex.moveTo(start + digits);
    return Integer.parseInt(regex.text().substring(start, start + digits), 16);
  }

  /** {@code \0} then one to three octal digits, at most {@code \0377}. */
  private static int octal(Regex regex) {
    int start = regex.position();
    int end = start;
    while (end < regex.text().length() && end - start < 3 && isOctal(regex.text().charAt(end))) {
      end++;
    }
    int point = Integer.parseInt(regex.text().substring(start, end), 8);
    if (point > 0377) {
      end--;
      point >>= 3;
    }
    regex.moveTo(end);
    return point;
  }

  private static boolean isOctal(char digit) {
    return digit >= '0' && digit <= '7';
  }
}
