package io.proptastic.paths;

/// Whose rules a path is drawn under, for `paths(PathProfile.WINDOWS)`: the separator it's joined
/// with, and which hostile names it draws. Provisional: which system's rules count is contested, so
/// a minor release may change what's drawn.
public enum PathProfile {
  /// POSIX's: joined with `/`, a backslash an ordinary character; `..`, `.git` in other cases and
  /// with code points macOS's HFS+ ignores, NFC and NFD, a backslash inside a name, and names past
  /// 255 characters.
  POSIX,
  /// Windows's: joined with `\`, a `/` a separator too; `..`, `.git` in other cases, its 8.3 short
  /// name `git~1`, device names such as `CON` and `COM1.txt`, trailing dots and spaces, NFC and
  /// NFD, a `/` inside a name, and names past 255 characters.
  WINDOWS,
  /// Every system's: joined with `/`, drawing each hostile name either of the others draws, for
  /// text that must be safe wherever it ends up. What `paths()` draws.
  PORTABLE
}
