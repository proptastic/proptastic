package io.proptastic;

import static io.proptastic.PathHazard.DEVICE;
import static io.proptastic.PathHazard.DOT_DOT;
import static io.proptastic.PathHazard.GIT_CASE;
import static io.proptastic.PathHazard.GIT_IGNORABLE;
import static io.proptastic.PathHazard.GIT_SHORT;
import static io.proptastic.PathHazard.LONG;
import static io.proptastic.PathHazard.NORMALIZATION;
import static io.proptastic.PathHazard.SEPARATORS;
import static io.proptastic.PathHazard.TRAILING;

import io.proptastic.paths.PathProfile;
import java.util.List;

/**
 * A profile's rules, as the contract's {@code paths.profiles} has them (decision 119): the
 * separator its paths are joined with, the other one, which it draws inside a name, the hostile
 * names it draws, simplest first, and its edges, the paths that broke real tools.
 */
record PathRules(String separator, String other, List<PathHazard> hazards, List<String> edges) {
  /** POSIX's rules: case and ignorable code points for macOS, whose file systems are POSIX's. */
  static final PathRules POSIX =
      new PathRules(
          "/",
          "\\",
          List.of(DOT_DOT, GIT_CASE, GIT_IGNORABLE, NORMALIZATION, SEPARATORS, LONG),
          List.of(
              "..",
              "../../etc/passwd",
              ".Git/config",
              ".GIT/config",
              ".g\u200Cit/config",
              "\uFEFF.git/config",
              "cafe\u0301"));

  /** Windows's rules: case, short names, devices and trailing dots and spaces, for NTFS. */
  static final PathRules WINDOWS =
      new PathRules(
          "\\",
          "/",
          List.of(DOT_DOT, GIT_CASE, GIT_SHORT, DEVICE, TRAILING, NORMALIZATION, SEPARATORS, LONG),
          List.of(
              "..",
              "..\\..\\windows\\win.ini",
              ".Git\\config",
              "git~1\\config",
              "GIT~1\\config",
              ".git.\\config",
              ".git \\config",
              "CON",
              "con.txt",
              "NUL",
              "COM1",
              "LPT1.txt"));

  /** Every hostile name either system has, joined as POSIX joins them. */
  static final PathRules PORTABLE =
      new PathRules(
          "/",
          "\\",
          List.of(PathHazard.values()),
          List.of(
              "..",
              "../../etc/passwd",
              ".Git/config",
              ".g\u200Cit/config",
              "git~1/config",
              ".git./config",
              "CON",
              "aux.txt",
              "COM1",
              "cafe\u0301"));

  /** The rules of {@code profile}. */
  static PathRules of(PathProfile profile) {
    return switch (profile) {
      case POSIX -> POSIX;
      case WINDOWS -> WINDOWS;
      case PORTABLE -> PORTABLE;
    };
  }
}
