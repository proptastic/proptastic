package io.proptastic;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * The hostile names {@code paths()} draws (decision 119), each a rule, never a list: one component
 * of a path that a file system reads as another name, or as no name at all. Each draws a component
 * from an ordinary name drawn before it and its own choices, the simplest first, and says the
 * choices it draws a component from.
 */
enum PathHazard {
  /** {@code ..}, the folder above: a path that climbs out of where it's put. */
  DOT_DOT("dotDot") {
    @Override
    String draw(Source source, String name, String other) {
      return "..";
    }

    @Override
    @Nullable Split choices(String component, String other) {
      return component.equals("..") ? Split.unnamed(new ArrayList<>()) : null;
    }
  },

  /** {@code .git} in another case, {@code .Git} first: the same folder where case is ignored. */
  GIT_CASE("gitCase") {
    @Override
    String draw(Source source, String name, String other) {
      return cased(GIT, 1 + source.even(GIT_CASES - 2L));
    }

    @Override
    @Nullable Split choices(String component, String other) {
      long mask = caseOf(GIT, component);
      return mask > 0 ? Split.unnamed(choicesOf(mask - 1)) : null;
    }
  },

  /**
   * {@code .git} with one code point HFS+ ignores in a name, a zero-width non-joiner first, before
   * any of its characters or after them all: {@code .git} to macOS.
   */
  GIT_IGNORABLE("gitIgnorable") {
    @Override
    String draw(Source source, String name, String other) {
      var ignorable = IGNORABLES.get((int) source.even(IGNORABLES.size() - 1L));
      var at = (int) source.even(GIT.length());
      return GIT.substring(0, at) + ignorable + GIT.substring(at);
    }

    @Override
    @Nullable Split choices(String component, String other) {
      for (int index = 0; index < IGNORABLES.size(); index++) {
        int at = component.indexOf(IGNORABLES.get(index));
        var without = at < 0 ? "" : component.substring(0, at) + component.substring(at + 1);
        if (without.equals(GIT)) {
          return Split.unnamed(choicesOf(index, at));
        }
      }
      return null;
    }
  },

  /** {@code git~1}, the 8.3 short name NTFS gives {@code .git}, in any case. */
  GIT_SHORT("gitShort") {
    @Override
    String draw(Source source, String name, String other) {
      return cased(GIT_SHORT_NAME, source.even(GIT_CASES - 1L));
    }

    @Override
    @Nullable Split choices(String component, String other) {
      long mask = caseOf(GIT_SHORT_NAME, component);
      return mask < 0 ? null : Split.unnamed(choicesOf(mask));
    }
  },

  /**
   * A Windows device name, {@code CON} first, in capitals or lower case, and sometimes an
   * extension, {@code CON.txt}, which Windows reads as the device all the same.
   */
  DEVICE("device") {
    @Override
    String draw(Source source, String name, String other) {
      var device = DEVICES.get((int) source.even(DEVICES.size() - 1L));
      var named = source.even(1) == 0 ? device : device.toLowerCase(Locale.ROOT);
      return source.flag(PathNames.EXTENSION) ? named + "." + PathNames.extension(source) : named;
    }

    @Override
    @Nullable Split choices(String component, String other) {
      int dot = component.indexOf('.');
      var named = dot < 0 ? component : component.substring(0, dot);
      int index = DEVICES.indexOf(named.toUpperCase(Locale.ROOT));
      boolean upper = named.equals(named.toUpperCase(Locale.ROOT));
      if (index < 0 || !(upper || named.equals(named.toLowerCase(Locale.ROOT)))) {
        return null;
      }
      var out = choicesOf(index, upper ? 0 : 1);
      var extension = dot < 0 ? null : PathNames.extensionChoices(component.substring(dot + 1));
      if (dot >= 0 && extension == null) {
        return null;
      }
      return Split.unnamed(
          extension == null ? PathNames.with(out, 0L) : joined(PathNames.with(out, 1L), extension));
    }
  },

  /**
   * The name, or {@code .git}, then one to three dots and spaces, {@code a.} first, which Windows
   * strips: {@code .git.} is {@code .git} there.
   */
  TRAILING("trailing") {
    @Override
    String draw(Source source, String name, String other) {
      var base = source.even(1) == 0 ? name : GIT;
      return base + PathNames.drawn(source, TRAILERS, MOST_TRAILING);
    }

    @Override
    @Nullable Split choices(String component, String other) {
      int end = component.length();
      while (end > 0 && TRAILERS.indexOf(component.charAt(end - 1)) >= 0) {
        end--;
      }
      var base = component.substring(0, end);
      var trail = PathNames.drawnChoices(component.substring(end), TRAILERS, MOST_TRAILING);
      if (trail == null) {
        return null;
      }
      if (base.equals(GIT)) {
        return Split.unnamed(joined(choicesOf(1), trail));
      }
      var name = PathNames.nameChoices(base);
      return name == null ? null : new Split(name, joined(choicesOf(0), trail));
    }
  },

  /**
   * The name, ending in an accented letter, composed as NFC writes it or decomposed as NFD does,
   * {@code a} and an e with an acute accent first: two names to code that compares code points, one
   * to macOS.
   */
  NORMALIZATION("normalization") {
    @Override
    String draw(Source source, String name, String other) {
      var letter = (int) source.even(COMPOSED.size() - 1L);
      return name + (source.even(1) == 0 ? COMPOSED : DECOMPOSED).get(letter);
    }

    @Override
    @Nullable Split choices(String component, String other) {
      for (int letter = 0; letter < COMPOSED.size(); letter++) {
        for (int form = 0; form < 2; form++) {
          var accent = (form == 0 ? COMPOSED : DECOMPOSED).get(letter);
          var name =
              component.endsWith(accent) ? PathNames.nameChoices(head(component, accent)) : null;
          if (name != null) {
            return new Split(name, choicesOf(letter, form));
          }
        }
      }
      return null;
    }
  },

  /**
   * The name and another with the profile's other separator between them, {@code a\a} first: one
   * name to POSIX, a folder and a name to Windows.
   */
  SEPARATORS("separators") {
    @Override
    String draw(Source source, String name, String other) {
      return name + other + PathNames.name(source);
    }

    @Override
    @Nullable Split choices(String component, String other) {
      int at = component.indexOf(other);
      var first = at < 0 ? null : PathNames.nameChoices(component.substring(0, at));
      var second = at < 0 ? null : PathNames.nameChoices(component.substring(at + other.length()));
      return first == null || second == null ? null : new Split(first, second);
    }
  },

  /** A name longer than {@link #LONGEST} characters, the most POSIX and NTFS allow in a name. */
  LONG("long") {
    @Override
    String draw(Source source, String name, String other) {
      var out = new StringBuilder();
      long length = LONGEST + 1 + source.even(LONG_EXTRA);
      while (out.length() < length) {
        out.append(PathNames.NAME.charAt((int) source.even(PathNames.NAME.length() - 1L)));
      }
      return out.toString();
    }

    @Override
    @Nullable Split choices(String component, String other) {
      long extra = component.length() - LONGEST - 1L;
      if (extra < 0 || extra > LONG_EXTRA) {
        return null;
      }
      var out = choicesOf(extra);
      for (int at = 0; at < component.length(); at++) {
        int index = PathNames.NAME.indexOf(component.charAt(at));
        if (index < 0) {
          return null;
        }
        out.add((long) index);
      }
      return Split.unnamed(out);
    }
  };

  /** The longest name POSIX's {@code NAME_MAX} and NTFS allow, in characters. */
  static final int LONGEST = 255;

  /** How many characters past one more than {@link #LONGEST} a long name may have. */
  static final long LONG_EXTRA = 44;

  /** Windows's device names, which are the device in any folder and with any extension. */
  static final List<String> DEVICES =
      List.of(
          "CON", "PRN", "AUX", "NUL", "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7",
          "COM8", "COM9", "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9");

  /**
   * The code points HFS+ leaves out when it compares names, each a format character: the zero-width
   * non-joiner and joiner, the directional marks, embeddings and overrides, the deprecated format
   * characters and the zero-width no-break space.
   */
  static final List<String> IGNORABLES =
      List.of(
          "\u200C", "\u200D", "\u200E", "\u200F", "\u202A", "\u202B", "\u202C", "\u202D", "\u202E",
          "\u206A", "\u206B", "\u206C", "\u206D", "\u206E", "\u206F", "\uFEFF");

  /** Accented letters as NFC writes them, each one code point. */
  static final List<String> COMPOSED = List.of("\u00E9", "\u00FC", "\u00F1", "\u00E5");

  /** The same letters as NFD writes them, a letter and a combining mark. */
  static final List<String> DECOMPOSED = List.of("e\u0301", "u\u0308", "n\u0303", "a\u030A");

  private static final String GIT = ".git";
  private static final String GIT_SHORT_NAME = "git~1";

  /** How many ways three letters can be cased. */
  private static final long GIT_CASES = 8;

  private static final String TRAILERS = ". ";
  private static final int MOST_TRAILING = 3;

  private final String word;

  PathHazard(String word) {
    this.word = word;
  }

  /** The hazard's name in the contract's {@code paths}. */
  String word() {
    return word;
  }

  /**
   * A component, from {@code name}, an ordinary name drawn before it, which only some hazards use,
   * and {@code other}, the separator the profile doesn't join with. The name comes first, so no
   * hostile name is drawn from fewer choices than the ordinary name {@code a}, which is the
   * simplest.
   */
  abstract String draw(Source source, String name, String other);

  /** The choices {@code component} is drawn from, or null if this can't draw it. */
  abstract @Nullable Split choices(String component, String other);

  /**
   * A hostile name's choices: the ordinary name's drawn before it, then its own after the choice of
   * hazard.
   */
  record Split(List<Long> name, List<Long> rest) {
    /**
     * A hazard's own choices, after a name it doesn't use, which the simplest, {@code a}, draws.
     */
    static Split unnamed(List<Long> rest) {
      return new Split(java.util.Objects.requireNonNull(PathNames.nameChoices("a")), rest);
    }
  }

  /** {@code text} with its letters in capitals where {@code mask}'s bits say, the first lowest. */
  static String cased(String text, long mask) {
    var out = new StringBuilder();
    int letter = 0;
    for (int at = 0; at < text.length(); at++) {
      char each = text.charAt(at);
      boolean isLetter = Character.isLetter(each);
      boolean upper = isLetter && (mask >> letter & 1) == 1;
      out.append(upper ? Character.toUpperCase(each) : each);
      letter += isLetter ? 1 : 0;
    }
    return out.toString();
  }

  /** The mask {@link #cased} makes {@code component} from {@code text} with, or -1. */
  static long caseOf(String text, String component) {
    for (long mask = 0; mask < GIT_CASES; mask++) {
      if (cased(text, mask).equals(component)) {
        return mask;
      }
    }
    return -1;
  }

  private static String head(String text, String tail) {
    return text.substring(0, text.length() - tail.length());
  }

  private static List<Long> choicesOf(long... choices) {
    var out = new ArrayList<Long>();
    for (long choice : choices) {
      out.add(choice);
    }
    return out;
  }

  private static List<Long> joined(List<Long> first, List<Long> second) {
    first.addAll(second);
    return first;
  }
}
