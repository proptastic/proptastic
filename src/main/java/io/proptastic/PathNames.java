package io.proptastic;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The ordinary names {@code paths()} joins (decision 120): one to eight lower-case letters, digits,
 * hyphens and underscores, sometimes with an extension of one to three letters. Each is drawn
 * character by character, the first from {@code a}, so a name shrinks toward {@code a}; and each
 * says the choices it's drawn from, so an edge can say its plain path's.
 */
final class PathNames {
  /** What a name is made of, in order: the first is the simplest. */
  static final String NAME = "abcdefghijklmnopqrstuvwxyz0123456789-_";

  /** What an extension is made of. */
  static final String LETTERS = "abcdefghijklmnopqrstuvwxyz";

  static final int MOST_NAME = 8;
  static final int MOST_EXTENSION = 3;

  /** How often a name grows by another character. */
  private static final double LONGER = 0.5;

  /** How often an ordinary name has an extension. */
  static final double EXTENSION = 0.3;

  private PathNames() {}

  /** A name, without an extension. */
  static String name(Source source) {
    return drawn(source, NAME, MOST_NAME);
  }

  /** An extension's letters, without its dot. */
  static String extension(Source source) {
    return drawn(source, LETTERS, MOST_EXTENSION);
  }

  /** One to {@code most} characters of {@code alphabet}, each past the first after a flag. */
  static String drawn(Source source, String alphabet, int most) {
    var out = new StringBuilder();
    do {
      out.append(alphabet.charAt((int) source.even(alphabet.length() - 1L)));
    } while (out.length() < most && source.flag(LONGER));
    return out.toString();
  }

  /** The choices {@link #name} draws {@code text} from, or null if it can't. */
  static @Nullable List<Long> nameChoices(String text) {
    return drawnChoices(text, NAME, MOST_NAME);
  }

  /** The choices {@link #extension} draws {@code text} from, or null if it can't. */
  static @Nullable List<Long> extensionChoices(String text) {
    return drawnChoices(text, LETTERS, MOST_EXTENSION);
  }

  /** The choices {@link #drawn} draws {@code text} from, or null if it can't. */
  static @Nullable List<Long> drawnChoices(String text, String alphabet, int most) {
    if (text.isEmpty() || text.length() > most) {
      return null;
    }
    var out = new ArrayList<Long>();
    for (int at = 0; at < text.length(); at++) {
      int index = alphabet.indexOf(text.charAt(at));
      if (index < 0) {
        return null;
      }
      if (at > 0) {
        out.add(1L);
      }
      out.add((long) index);
    }
    return text.length() < most ? with(out, 0L) : out;
  }

  /** {@code choices}, then {@code choice}. */
  static List<Long> with(List<Long> choices, long choice) {
    choices.add(choice);
    return choices;
  }
}
