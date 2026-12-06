package io.proptastic;

import io.proptastic.core.Escaped;
import io.proptastic.core.Plain;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A domain whose draw a failure names by a label, {@code .named("low")}: it draws as the domain
 * does, from the same choices and with the same shape, so a label changes no seed, corpus entry or
 * shrink. The label is for output only, the counterexample line, {@code fails for any}, the sizes
 * table and a pin's block comment, so it needn't be a Java name (decision 141).
 */
final class Named<T> extends Domain<T> {
  private final Domain<T> domain;
  private final String label;

  private Named(Domain<T> domain, String label) {
    this.domain = domain;
    this.label = label;
  }

  /**
   * {@code domain} named {@code label}, refused if it's empty, could end a pin's block comment or
   * break a line, or holds a Unicode escape, which javac reads even in a comment.
   */
  static <T> Named<T> of(Domain<T> domain, String label) {
    if (label.isEmpty()) {
      throw new IllegalArgumentException("a draw's name can't be empty");
    }
    if (label.contains("*/")) {
      throw new IllegalArgumentException(
          "a draw's name can't hold */, which would end the comment a pin names it in: " + label);
    }
    if (label.chars().anyMatch(Named::breaksALine)) {
      throw new IllegalArgumentException("a draw's name is one line: " + shown(label));
    }
    if (label.contains("\\u")) {
      throw new IllegalArgumentException(
          "a draw's name can't hold \\u, which javac reads as a character even in a comment: "
              + label);
    }
    var unwrapped = domain instanceof Named<T> named ? named.domain : domain;
    return new Named<>(unwrapped, shown(label));
  }

  /** The label as output shows it: a character proptastic escapes in a value escaped here too. */
  private static String shown(String label) {
    var out = new StringBuilder();
    label
        .codePoints()
        .forEach(
            point -> {
              if (Escaped.escaped(point)) {
                for (char unit : Character.toChars(point)) {
                  out.append(Plain.format("\\u%04x", (int) unit));
                }
              } else {
                out.appendCodePoint(point);
              }
            });
    return out.toString();
  }

  private static boolean breaksALine(int point) {
    return point == '\n' || point == '\r' || point == 0x85 || point == 0x2028 || point == 0x2029;
  }

  /** The label {@code domain} was given, if it was the last thing said of it. */
  static @Nullable String labelOf(Domain<?> domain) {
    return domain instanceof Named<?> named ? named.label : null;
  }

  @Override
  T drawFrom(Source source) {
    return domain.drawFrom(source);
  }

  @Override
  String shape() {
    return domain.shape();
  }

  @Override
  long @Nullable [] plainChoices(T value) {
    return domain.plainChoices(value);
  }

  /** The domain without {@code values}, as it leaves them out, still named. */
  @Override
  Domain<T> without(List<T> values) {
    return new Named<>(domain.without(values), label);
  }
}
