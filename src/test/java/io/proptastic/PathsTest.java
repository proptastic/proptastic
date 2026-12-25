package io.proptastic;

import static io.proptastic.Proptastic.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.proptastic.core.Choices;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Settings;
import io.proptastic.core.TypedChoices;
import io.proptastic.paths.PathProfile;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The paths module: each profile draws its hostile names and only those, ordinary paths still come
 * up, its edges are paths its plain draws reach, and a failure shrinks to the smallest name that
 * still fails (decision 120). Each name is recognised here by rules written apart from the
 * module's.
 */
class PathsTest {
  private static final Pattern DEVICE =
      Pattern.compile("(?<device>CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])");

  @BeforeEach
  void freshly() {
    System.setProperty(Settings.REPLAY, "false");
    System.setProperty(Settings.CORPUS, "off");
  }

  @AfterEach
  void asBefore() {
    System.clearProperty(Settings.REPLAY);
    System.clearProperty(Settings.CORPUS);
  }

  private static List<String> drawn(Domain<String> domain) {
    var drawn = new ArrayList<String>();
    forAll(domain).tries(2_000).seed(0x5eedL).check(drawn::add);
    return drawn;
  }

  /** The failure {@code holds} gives on {@code domain}, shrunk. */
  private static PropertyFailure failure(Domain<String> domain, Predicate<String> holds) {
    return assertThrows(
        PropertyFailure.class,
        () ->
            forAll(domain)
                .seed(0x5eedL)
                .check(path -> {
                  if (!holds.test(path)) {
                    throw new AssertionError(path);
                  }
                }));
  }

  /** What a name is to a file system, by rules of the test's own. */
  enum Kind {
    DOT_DOT,
    GIT_CASE,
    GIT_IGNORABLE,
    GIT_SHORT,
    DEVICE,
    TRAILING,
    NORMALIZATION,
    SEPARATORS,
    LONG
  }

  /** The kinds of hostile name {@code path}'s names are, split at {@code separator}. */
  private static Set<Kind> kinds(String path, String separator, String other) {
    var kinds = EnumSet.noneOf(Kind.class);
    for (var name : path.split(Pattern.quote(separator), -1)) {
      kinds.addAll(kinds(name, other));
    }
    return kinds;
  }

  private static Set<Kind> kinds(String name, String other) {
    var kinds = EnumSet.noneOf(Kind.class);
    var withoutFormat =
        name.codePoints().filter(point -> Character.getType(point) != Character.FORMAT);
    var visible =
        withoutFormat
            .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
            .toString();
    when(kinds, Kind.DOT_DOT, name.equals(".."));
    when(kinds, Kind.GIT_CASE, name.equalsIgnoreCase(".git") && !name.equals(".git"));
    when(kinds, Kind.GIT_IGNORABLE, !visible.equals(name) && visible.equalsIgnoreCase(".git"));
    when(kinds, Kind.GIT_SHORT, name.equalsIgnoreCase("git~1"));
    var base = name.contains(".") ? name.substring(0, name.indexOf('.')) : name;
    when(kinds, Kind.DEVICE, DEVICE.matcher(base.toUpperCase(Locale.ROOT)).matches());
    when(kinds, Kind.TRAILING, !name.equals("..") && (name.endsWith(".") || name.endsWith(" ")));
    when(
        kinds,
        Kind.NORMALIZATION,
        !Normalizer.normalize(name, Normalizer.Form.NFD).equals(name)
            || !Normalizer.normalize(name, Normalizer.Form.NFC).equals(name));
    when(kinds, Kind.SEPARATORS, name.contains(other));
    when(kinds, Kind.LONG, name.length() > 255);
    return kinds;
  }

  private static void when(Set<Kind> kinds, Kind kind, boolean holds) {
    if (holds) {
      kinds.add(kind);
    }
  }

  private static Set<Kind> drawnKinds(PathProfile profile, String separator, String other) {
    var kinds = EnumSet.noneOf(Kind.class);
    for (var path : drawn(paths(profile))) {
      kinds.addAll(kinds(path, separator, other));
    }
    return kinds;
  }

  @Test
  void posixDrawsCaseIgnorablesNormalizationBackslashesAndLongNames() {
    assertThat(drawnKinds(PathProfile.POSIX, "/", "\\"))
        .containsExactlyInAnyOrder(
            Kind.DOT_DOT,
            Kind.GIT_CASE,
            Kind.GIT_IGNORABLE,
            Kind.NORMALIZATION,
            Kind.SEPARATORS,
            Kind.LONG);
  }

  @Test
  void windowsDrawsShortNamesDevicesAndTrailingDotsButNoIgnorables() {
    assertThat(drawnKinds(PathProfile.WINDOWS, "\\", "/"))
        .containsExactlyInAnyOrder(
            Kind.DOT_DOT,
            Kind.GIT_CASE,
            Kind.GIT_SHORT,
            Kind.DEVICE,
            Kind.TRAILING,
            Kind.NORMALIZATION,
            Kind.SEPARATORS,
            Kind.LONG);
  }

  @Test
  void portableDrawsEveryHostileName() {
    assertThat(drawnKinds(PathProfile.PORTABLE, "/", "\\"))
        .containsExactlyInAnyOrder(Kind.values());
    assertThat(drawn(paths())).isEqualTo(drawn(paths(PathProfile.PORTABLE)));
  }

  @Test
  void ordinaryPathsStillComeUp() {
    for (var profile : PathProfile.values()) {
      var rules = PathRules.of(profile);
      var drawn = drawn(paths(profile));
      var ordinary =
          drawn.stream()
              .filter(path -> kinds(path, rules.separator(), rules.other()).isEmpty())
              .count();
      assertThat(ordinary).as("%s's ordinary paths", profile).isGreaterThan(drawn.size() / 2);
      assertThat(drawn)
          .as("%s's paths have up to five names", profile)
          .allMatch(path -> path.split(Pattern.quote(rules.separator()), -1).length <= 5)
          .anyMatch(path -> path.split(Pattern.quote(rules.separator()), -1).length == 5);
    }
  }

  /** Whether {@code domain}'s plain draw reaches {@code path}: its choices for it draw it again. */
  private static boolean reaches(PathDomain domain, String path) {
    var plain = domain.plainChoices(path);
    if (plain == null) {
      return false;
    }
    var replay = Choices.replay(TypedChoices.untyped(plain));
    return domain.drawFrom(new Source(replay)).equals(path);
  }

  @Test
  void eachEdgeIsDrawnAndIsAPathThePlainDrawReaches() {
    for (var profile : PathProfile.values()) {
      var domain = new PathDomain(profile);
      var edges = PathRules.of(profile).edges();
      assertThat(edges).as("%s's edges", profile).allMatch(edge -> reaches(domain, edge));
      assertThat(drawn(domain)).as("%s's edges, drawn", profile).containsAll(edges);
    }
  }

  @Test
  void thePlainDrawReachesEachPathDrawn() {
    for (var profile : PathProfile.values()) {
      var domain = new PathDomain(profile);
      assertThat(drawn(domain)).as("%s's paths", profile).allMatch(path -> reaches(domain, path));
    }
  }

  @Test
  void thePlainDrawSaysNothingOfAPathItCantDraw() {
    var portable = new PathDomain(PathProfile.PORTABLE);
    var unreachable =
        List.of(
            "",
            "a/a/a/a/a/a",
            "A",
            ".git",
            "Con",
            "a.text",
            "a".repeat(301),
            "a\\a\\a",
            ".g\u200c\u200cit",
            "gi~1",
            "a.  . ");
    assertThat(unreachable).noneMatch(path -> portable.plainChoices(path) != null);
    var posix = new PathDomain(PathProfile.POSIX);
    assertThat(List.of("CON", "git~1", "a.")).noneMatch(path -> reaches(posix, path));
    assertThat(reaches(posix, "a".repeat(256))).isTrue();
    assertThat(reaches(posix, "a".repeat(300))).isTrue();
  }

  @Test
  void aPathShrinksTowardA() {
    for (var profile : PathProfile.values()) {
      assertThat(failure(paths(profile), path -> false).input()).isEqualTo("path = \"a\"");
    }
  }

  /** A guard that knows the device names but not that an extension leaves each a device. */
  private static boolean refusesDevices(String path) {
    for (var name : path.split("/", -1)) {
      if (DEVICE.matcher(name.toUpperCase(Locale.ROOT)).matches()) {
        return true;
      }
    }
    return false;
  }

  @Test
  void aDeviceWithAnExtensionShrinksToTheFirstDeviceAndTheShortestExtension() {
    var failure =
        failure(
            paths(), path -> refusesDevices(path) || !kinds(path, "/", "\\").contains(Kind.DEVICE));
    assertThat(failure.input()).isEqualTo("path = \"CON.a\"");
  }

  @Test
  void dotGitInAnotherCaseShrinksToOneCapital() {
    var failure =
        failure(
            paths(PathProfile.WINDOWS), path -> !kinds(path, "\\", "/").contains(Kind.GIT_CASE));
    assertThat(failure.input()).isEqualTo("path = \".Git\"");
  }

  @Test
  void anIgnorableCodePointIsEscapedInThePinLine() {
    var failure =
        failure(
            paths(PathProfile.POSIX), path -> !kinds(path, "/", "\\").contains(Kind.GIT_IGNORABLE));
    assertThat(failure.input()).isEqualTo("path = \"\\u200c.git\"");
    assertThat(failure.pin()).contains(".example(\"\\u200c.git\")");
  }

  @Test
  void eachAccentedLetterIsWrittenAsNfcAndNfdWriteIt() {
    for (int letter = 0; letter < PathHazard.COMPOSED.size(); letter++) {
      var composed = PathHazard.COMPOSED.get(letter);
      assertThat(composed.codePointCount(0, composed.length())).isOne();
      assertThat(Normalizer.normalize(composed, Normalizer.Form.NFD))
          .isEqualTo(PathHazard.DECOMPOSED.get(letter));
      assertThat(Normalizer.normalize(PathHazard.DECOMPOSED.get(letter), Normalizer.Form.NFC))
          .isEqualTo(composed);
    }
  }

  @Test
  void eachIgnorableIsAFormatCharacter() {
    assertThat(PathHazard.IGNORABLES)
        .allMatch(point -> Character.getType(point.codePointAt(0)) == Character.FORMAT);
  }

  @Test
  void theProfilesNamesAreTheirShapes() {
    var shapes = new TreeSet<String>();
    for (var profile : PathProfile.values()) {
      shapes.add(new PathDomain(profile).shape());
    }
    assertThat(shapes).containsExactly("paths(portable)", "paths(posix)", "paths(windows)");
  }

  @Test
  void thePlainDrawSaysNothingOfANameThatIsAlmostAHazard() {
    var portable = new PathDomain(PathProfile.PORTABLE);
    // a device whose extension isn't one, a separator between a name and none, a long name with a
    // character no name has
    assertThat(List.of("CON.TXT", "A\\a", "A" + "a".repeat(PathHazard.LONGEST)))
        .noneMatch(path -> portable.plainChoices(path) != null);
  }

  @Test
  void aTrailingDotAndAnAccentFollowTheOrdinaryNameTheyreDrawnFrom() {
    assertThat(reaches(new PathDomain(PathProfile.WINDOWS), "a.")).isTrue();
    assertThat(reaches(new PathDomain(PathProfile.POSIX), "a" + PathHazard.COMPOSED.get(0)))
        .isTrue();
  }

  @Test
  void aMaskCapitalisesTheLettersItNamesAndSkipsWhatIsntALetter() {
    assertThat(PathHazard.cased(".git", 0b001)).isEqualTo(".Git");
    assertThat(PathHazard.cased(".git", 0b100)).isEqualTo(".giT");
    assertThat(PathHazard.cased("git~1", 0b111)).isEqualTo("GIT~1");
    // a Roman numeral has a capital, but is a number to Unicode, not a letter
    assertThat(PathHazard.cased("\u2170a", 0b1)).isEqualTo("\u2170A");
    assertThat(PathHazard.caseOf(".git", ".giT")).isEqualTo(4);
  }

  @Test
  void aPathWithRoomForAnotherNameEndsOnTheFlagThatSaysNoMore() {
    var portable = new PathDomain(PathProfile.PORTABLE);
    var one = Objects.requireNonNull(portable.plainChoices("a"));
    var five = Objects.requireNonNull(portable.plainChoices("a/a/a/a/a"));
    // no edge, the name, then no more; with the most names, a flag before each past the first and
    // none at the end
    int name = one.length - 2;
    assertThat(one[one.length - 1]).isZero();
    assertThat(five).hasSize(1 + 5 * name + 4);
  }

  /** `A.` trails a dot, but after a name no draw makes: Windows's draw says nothing of it. */
  @Test
  void aTrailingDotAfterANameNoDrawMakesIsntReached() {
    assertThat(new PathDomain(PathProfile.WINDOWS).plainChoices("A.")).isNull();
  }
}
