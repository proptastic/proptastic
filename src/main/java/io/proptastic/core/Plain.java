package io.proptastic.core;

import com.google.errorprone.annotations.FormatMethod;
import com.google.errorprone.annotations.FormatString;
import io.proptastic.Internal;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * Text proptastic writes, formatted the same on every machine (decision 72): a count grouped with
 * English commas, {@code 1,501}, a share with a point, {@code 12.5%}, and ASCII digits, whatever
 * the JVM's default locale. {@code String.format} and {@code formatted} use that locale, so a
 * German machine would write {@code 1.501} and {@code 12,5%}; Checkstyle refuses both outside this
 * class.
 */
@Internal
public final class Plain {
  private Plain() {}

  /** {@code format} with {@code args}, as {@link String#format} would in English. */
  @FormatMethod
  public static String format(@FormatString String format, @Nullable Object... args) {
    return String.format(Locale.ROOT, format, args);
  }
}
