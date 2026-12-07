package io.proptastic.paths;

/**
 * Whose rules a path is drawn under, for {@code paths(PathProfile.WINDOWS)} (decision 120): the
 * separator it's joined with, and which hostile names it draws. Provisional, as which system's
 * rules count is contested.
 */
public enum PathProfile {
  /**
   * POSIX's: joined with {@code /}, a backslash an ordinary character; {@code ..}, {@code .git} in
   * other cases and with code points macOS's HFS+ ignores, NFC and NFD, a backslash inside a name,
   * and names past 255 characters.
   */
  POSIX,
  /**
   * Windows's: joined with {@code \}, a {@code /} a separator too; {@code ..}, {@code .git} in
   * other cases, its 8.3 short name {@code git~1}, device names such as {@code CON} and {@code
   * COM1.txt}, trailing dots and spaces, NFC and NFD, a {@code /} inside a name, and names past 255
   * characters.
   */
  WINDOWS,
  /**
   * Every system's: joined with {@code /}, drawing each hostile name either of the others draws,
   * for text that must be safe wherever it ends up. What {@code paths()} draws.
   */
  PORTABLE
}
