package io.proptastic.commands;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * A choice sequence as the library's files write it, each choice its value and its bound, unsigned,
 * one space apart: {@code 1/1 124/255 0/1}. The text is the contract's {@code
 * counterexamples.choices} grammar; a value alone is read with the bound 2^64-1, and anything else
 * is refused, never guessed at.
 *
 * @param text the text as the file wrote it, which ids and corpus names are worked from
 * @param values each choice's value, unsigned
 */
public record Choices(String text, List<Long> values) {
  /** Zero, or ASCII digits without a leading zero. */
  private static final Pattern NUMBER = Pattern.compile("0|[1-9][0-9]*");

  /** {@code text}, as a {@code choices=} line holds it after the {@code =}. */
  public static Choices parse(String text) {
    var values = new ArrayList<Long>();
    if (!text.isEmpty()) {
      for (var word : text.split(" ", -1)) {
        values.add(value(word, text));
      }
    }
    return new Choices(text, List.copyOf(values));
  }

  /** How many choices there are. */
  public int size() {
    return values.size();
  }

  private static long value(String word, String text) {
    if (word.isEmpty()) {
      throw new IllegalArgumentException(
          "`"
              + text
              + "` has a space too many: choices are one space apart, with none before the"
              + " first or after the last");
    }
    int slash = word.indexOf('/');
    var value = number(slash < 0 ? word : word.substring(0, slash));
    var bound = slash < 0 ? Optional.of(-1L) : number(word.substring(slash + 1));
    if (value.isEmpty() || bound.isEmpty()) {
      throw new IllegalArgumentException(
          "`" + word + "` isn't a choice, which is a value and its bound, as `124/255`");
    }
    return value.get();
  }

  /** {@code digits} as an unsigned 64-bit number, when they're one. */
  private static Optional<Long> number(String digits) {
    if (!NUMBER.matcher(digits).matches()) {
      return Optional.empty();
    }
    try {
      return Optional.of(Long.parseUnsignedLong(digits));
    } catch (NumberFormatException e) {
      return Optional.empty();
    }
  }
}
