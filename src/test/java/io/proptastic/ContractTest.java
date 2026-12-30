package io.proptastic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.proptastic.core.Choices;
import io.proptastic.core.Corpus;
import io.proptastic.core.Events;
import io.proptastic.core.FileName;
import io.proptastic.core.Spans;
import io.proptastic.core.Store;
import io.proptastic.core.Token;
import io.proptastic.core.TypedChoices;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The Java edition keeps the editions' contract (contract/v1.json). Every public name a property's
 * author writes is one of the contract's words, or an item of a difference registered for Java;
 * every word is here; and no word another edition's difference registers, nor one the contract
 * holds back from 1.0, is. The same for types. A difference the contract doesn't record fails,
 * naming the name and what to do, and so does a recorded one that has gone.
 *
 * <p>The author's surface is the public classes of {@code io.proptastic} and {@code
 * io.proptastic.bounds}: their public methods, static or not. Left out are the interfaces a lambda
 * implements ({@code Check}, {@code Make1} to {@code Make6}), whose method names nobody writes, and
 * a record's accessors, which are its components' names. {@code io.proptastic.core} is the
 * engine's, public only so the packages can reach it; an author meets only {@code PropertyFailure}
 * there, registered as J2.
 *
 * <p>VOCABULARY.md stays the readable spec: it must name every word and type the contract has, in
 * each edition's casing, so the two can't drift apart.
 *
 * <p>The CLI's section is checked for what the Java edition can see of it: each command's options
 * are declared, each option's variables are the library's settings or the CLI's own, each exit and
 * error code has one meaning, and the stores are where the library keeps them. The CLI itself, in
 * proptastic-rs, checks the rest against the same file.
 */
class ContractTest {
  private static final String EDITION = "java";
  private static final Path CONTRACT_FILE = Path.of("contract/v1.json");
  private static final Path VOCABULARY = Path.of("VOCABULARY.md");
  private static final JsonNode CONTRACT = read();
  private static final JsonNode COUNTEREXAMPLES = CONTRACT.get("counterexamples");
  private static final Set<String> KINDS = Set.of("language", "output", "pending", "absent");
  private static final Set<String> STATUSES = Set.of("kept", "pending", "planned");

  /** The methods every enum has, the language's, not words: {@code values} and {@code valueOf}. */
  private static final Set<String> ENUMS = Set.of("values", "valueOf");

  private static final Set<String> WORD_STATUSES = Set.of("planned", "provisional");
  private static final Pattern ITEM =
      Pattern.compile("(?<kind>word|type|package|scalar|setting):(?<name>.+)");
  private static final List<String> PACKAGES =
      List.of(
          "io.proptastic", "io.proptastic.bounds", "io.proptastic.serials", "io.proptastic.paths");
  private static final Pattern OPTION = Pattern.compile("--[a-z]+(?<word>-[a-z]+)*");
  private static final Set<String> OPTION_KINDS = Set.of("flag", "value", "repeated");
  private static final Set<String> WHO_ELSE = Set.of("library", "mutastic");
  private static final Pattern PROVENANCE = Pattern.compile("^sha256:[0-9a-f]{64}$");

  /**
   * Each edition that has begun names its repository, under the organisation's GitHub, which the
   * site's editions table links. Only a planned edition may have none yet.
   */
  @Test
  void eachEditionBegunNamesItsRepository() {
    for (var edition : editions()) {
      var entry = CONTRACT.get("editions").get(edition);
      if (!text(entry.get("status")).equals("planned")) {
        assertThat(entry.has("repository")).as("%s names its repository", edition).isTrue();
        assertThat(text(entry.get("repository")))
            .as("%s's repository", edition)
            .startsWith("https://github.com/proptastic/proptastic");
      }
    }
  }

  @Test
  void theContractIsWellFormed() {
    assertThat(text(CONTRACT.get("schema"))).isEqualTo("proptastic.contract/v1");
    var editions = editions();
    assertThat(editions).contains(EDITION, text(CONTRACT.get("reference")));
    for (var edition : editions) {
      assertThat(STATUSES)
          .as("%s's status", edition)
          .contains(text(CONTRACT.get("editions").get(edition).get("status")));
    }
    assertThat(words(CONTRACT.get("words"), "word")).doesNotHaveDuplicates();
    for (var word : CONTRACT.get("words").values()) {
      if (word.has("status")) {
        assertThat(WORD_STATUSES)
            .as("%s's status", text(word.get("word")))
            .contains(text(word.get("status")));
      }
    }
    assertThat(words(CONTRACT.get("types"), "type")).doesNotHaveDuplicates();
    var ids = new ArrayList<String>();
    CONTRACT.get("decisions").values().forEach(decision -> ids.add(text(decision.get("id"))));
    assertThat(ids).as("decision ids").doesNotHaveDuplicates();
    ids.clear();
    for (var difference : CONTRACT.get("differences").values()) {
      var id = text(difference.get("id"));
      ids.add(id);
      if (each(difference)) {
        assertThat(text(difference.get("binding"))).as("%s's binding", id).isNotBlank();
        continue;
      }
      assertThat(KINDS).as("%s's kind", id).contains(text(difference.get("kind")));
      if (absent(difference)) {
        assertThat(text(difference.get("substitute"))).as("%s's substitute", id).isNotBlank();
      }
      assertThat(editions).as("%s's editions", id).containsAll(strings(difference.get("editions")));
      for (var item : items(difference)) {
        assertThat(ITEM.matcher(item).matches())
            .as("%s's item %s is word:, type:, package:, scalar: or setting:", id, item)
            .isTrue();
      }
    }
    assertThat(ids).as("difference ids").doesNotHaveDuplicates();
  }

  @Test
  void theContractHasAProvenance() {
    assertThat(CONTRACT.has("provenance")).as("provenance").isTrue();
    assertThat(text(CONTRACT.get("provenance"))).matches(PROVENANCE);
  }

  @Test
  void everyEditionWithBindingsBindsEachDifferenceAndNoMore() {
    var keys = new TreeSet<String>();
    for (var difference : CONTRACT.get("differences").values()) {
      if (each(difference)) {
        keys.add(text(difference.get("binding")));
      }
    }
    assertThat(keys).as("the differences every edition binds").isNotEmpty();
    for (var edition : editions()) {
      var entry = CONTRACT.get("editions").get(edition);
      if (text(entry.get("status")).equals("planned")) {
        assertThat(entry.get("bindings")).as("%s, planned, binds nothing yet", edition).isNull();
        continue;
      }
      var bound = new TreeSet<String>();
      entry.get("bindings").propertyNames().forEach(bound::add);
      assertThat(bound)
          .as("%s's bindings: one for each `each` difference", edition)
          .isEqualTo(keys);
      entry.get("bindings").values().forEach(said -> assertThat(text(said)).isNotBlank());
    }
    assertThat(text(CONTRACT.get("editions").get(EDITION).get("status"))).isEqualTo("kept");
  }

  @Test
  void eachSchemaIsTheOneTheContractPins() throws Exception {
    var schemas = CONTRACT.get("schemas");
    var ids = new TreeMap<String, String>();
    for (var name : List.of("events", "manifest", "proposals", "report")) {
      var schema = schemas.get(name);
      var file = Path.of(text(schema.get("file")));
      var hash =
          HexFormat.of()
              .formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
      assertThat(hash)
          .as("%s's sha256: a change to the schema changes the contract's pin with it", file)
          .isEqualTo(text(schema.get("sha256")));
      ids.put(name, text(schema.get("id")));
    }
    assertThat(ids.get("events")).isEqualTo(io.proptastic.core.Events.SCHEMA);
    assertThat(ids.get("manifest")).isEqualTo(io.proptastic.core.Manifest.SCHEMA);
    var manifest = SchemasTest.read(SchemasTest.MANIFEST);
    assertThat(text(manifest.get("properties").get("schema").get("const")))
        .isEqualTo(io.proptastic.core.Manifest.SCHEMA);
    // A field added within v1 is optional, so a manifest written before it is still v1.
    var required = new ArrayList<String>();
    for (var field : CONTRACT.get("manifest").get("fields").values()) {
      if (!field.has("optional")) {
        required.add(text(field.get("field")));
      }
    }
    assertThat(strings(manifest.get("$defs").get("property").get("required")))
        .as("the manifest schema requires each of the contract's fields but those added in v1")
        .isEqualTo(required);
    assertThat(manifest.get("$defs").get("property").get("properties").propertyNames())
        .as("the manifest schema describes each of the contract's fields")
        .containsExactlyElementsOf(io.proptastic.core.Manifest.FIELDS);
    var events = SchemasTest.read(SchemasTest.EVENTS);
    assertThat(text(events.get("$defs").get("schema").get("const")))
        .isEqualTo(io.proptastic.core.Events.SCHEMA);
  }

  @Test
  void theManifestHasTheContractsFieldsInOrder() {
    assertThat(text(CONTRACT.get("manifest").get("schema")))
        .isEqualTo(io.proptastic.core.Manifest.SCHEMA);
    var fields = new ArrayList<String>();
    CONTRACT
        .get("manifest")
        .get("fields")
        .values()
        .forEach(field -> fields.add(text(field.get("field"))));
    assertThat(io.proptastic.core.Manifest.FIELDS).isEqualTo(fields);
  }

  /** A difference's {@code setting:} item names one of the contract's settings, by its variable. */
  @Test
  void everySettingItemIsTheContractsVariable() {
    var variables = new TreeSet<String>();
    CONTRACT
        .get("settings")
        .get("variables")
        .values()
        .forEach(setting -> variables.add(text(setting.get("variable"))));
    var named = new TreeSet<String>();
    for (var difference : CONTRACT.get("differences").values()) {
      for (var item : items(difference)) {
        var parts = ITEM.matcher(item);
        if (parts.matches() && parts.group("kind").equals("setting")) {
          named.add(parts.group("name"));
        }
      }
    }
    assertThat(named).as("the differences' setting: items").isNotEmpty();
    assertThat(variables).as("the settings the differences name").containsAll(named);
  }

  @Test
  void theSettingsAreTheContractsVariablesInOrder() {
    var variables = new ArrayList<String>();
    CONTRACT
        .get("settings")
        .get("variables")
        .values()
        .forEach(setting -> variables.add(text(setting.get("variable"))));
    var read =
        Stream.of(io.proptastic.core.Setting.values()).map(setting -> setting.env()).toList();
    assertThat(read)
        .as("the settings the library reads: add each to contract/v1.json's settings too")
        .isEqualTo(variables);
  }

  @Test
  void everyPublicNameIsAWordOrARegisteredDifference() {
    var expected = new TreeSet<>(words(CONTRACT.get("words"), "word"));
    expected.removeAll(planned());
    expected.removeAll(inOtherJars());
    expected.addAll(registered("word", true));
    var found = publicNames();

    var unregistered = new TreeSet<>(found);
    unregistered.removeAll(expected);
    assertThat(unregistered)
        .as(
            "public names the contract doesn't have: add each to contract/v1.json's words and to"
                + " VOCABULARY.md, or register it as a Java difference (an item word:<name>)")
        .isEmpty();
    var gone = new TreeSet<>(expected);
    gone.removeAll(found);
    assertThat(gone)
        .as(
            "the contract's words the Java edition doesn't have: add them, or register their"
                + " absence as a difference for the other editions")
        .isEmpty();
  }

  @Test
  void aPlannedWordIsntBuiltYet() {
    var built = new TreeSet<>(planned());
    built.retainAll(publicNames());
    assertThat(built)
        .as(
            "planned words the Java edition has: drop their \"status\": \"planned\" in"
                + " contract/v1.json (decision 78)")
        .isEmpty();
  }

  @Test
  void theCalendarIsWhatItSays() {
    var calendar = CONTRACT.get("calendar");
    var anchor = LocalDate.parse(text(calendar.get("anchor")));
    assertThat(anchor.getDayOfWeek()).as("the anchor's day").isEqualTo(DayOfWeek.MONDAY);
    assertThat(anchor.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)).as("the anchor's ISO week").isOne();
    assertThat(anchor.get(IsoFields.WEEK_BASED_YEAR)).isEqualTo(anchor.getYear());
    assertThat(anchor.isLeapYear()).as("the anchor's year is a leap year").isFalse();
    var window = calendar.get("window");
    var from = LocalDate.parse(text(window.get("atLeast")));
    var to = LocalDate.parse(text(window.get("atMost")));
    assertThat(ChronoUnit.DAYS.between(from, to) + 1)
        .as("the window's days")
        .isEqualTo(window.get("days").asLong());
    assertThat(window.get("days").asLong()).as("under .exhaustively()'s most").isLessThan(100_000);
    assertThat(calendar.get("edgeClasses").size()).isEqualTo(10);
    assertThat(DateDomain.ANCHOR).as("Java's anchor").isEqualTo(anchor);
    assertThat(DateDomain.EARLIEST).isEqualTo(from);
    assertThat(DateDomain.LATEST).isEqualTo(to);
    assertThat(DateDomain.EDGE_SHARE).isEqualTo(calendar.get("edgeShare").asDouble());
    assertThat(DateDomain.MOST_DAYS).isEqualTo(100_000);
  }

  /** Java's zones and transition widths are the contract's, in its order (decision 91). */
  @Test
  void theZonesAreTheCalendars() {
    var calendar = CONTRACT.get("calendar");
    assertThat(ZoneDomain.ZONES)
        .map(java.time.ZoneId::getId)
        .containsExactlyElementsOf(strings(calendar.get("zones")));
    assertThat(ZonedDomain.WIDTHS)
        .map(java.time.Duration::getSeconds)
        .containsExactlyElementsOf(
            calendar.get("zoneEdgeSeconds").valueStream().map(JsonNode::asLong).toList());
    assertThat(ZoneDomain.ZONES.get(0).getRules().isFixedOffset()).as("UTC first").isTrue();
    assertThat(ZoneDomain.ZONES.stream().skip(1)).allMatch(ZoneDomain::region);
  }

  /**
   * Java's identifier countries are the contract's, and each golden one its check (decision 98).
   */
  @Test
  void theGoldenIdentifiersAreJavas() {
    var identifiers = CONTRACT.get("identifiers");
    assertThat(Identifier.IBAN_COUNTRIES)
        .containsExactlyElementsOf(strings(identifiers.get("ibanCountries")));
    assertThat(Identifier.ISIN_COUNTRIES)
        .containsExactlyElementsOf(strings(identifiers.get("isinCountries")));
    for (var golden : identifiers.get("golden").values()) {
      var kind = Identifier.valueOf(text(golden.get("kind")).toUpperCase(Locale.ROOT));
      assertThat(kind.withCheck(text(golden.get("body"))))
          .as("%s", golden)
          .isEqualTo(text(golden.get("value")));
      assertThat(kind.valid(text(golden.get("value")))).isTrue();
    }
  }

  /**
   * Each profile's separators, hazards and edges are the contract's, in its order, and so are the
   * device names, the ignorable code points, the accented letters and the longest name (decision
   * 120).
   */
  @Test
  void thePathRulesAreTheContracts() {
    var paths = CONTRACT.get("paths");
    for (var profile : io.proptastic.paths.PathProfile.values()) {
      var said = paths.get("profiles").get(profile.name().toLowerCase(Locale.ROOT));
      var rules = PathRules.of(profile);
      assertThat(rules.separator())
          .as("%s's separator", profile)
          .isEqualTo(text(said.get("separator")));
      assertThat(rules.other()).as("%s's other", profile).isEqualTo(text(said.get("other")));
      assertThat(rules.hazards())
          .extracting(PathHazard::word)
          .as("%s's hazards", profile)
          .containsExactlyElementsOf(strings(said.get("hazards")));
      assertThat(rules.edges())
          .as("%s's edges", profile)
          .containsExactlyElementsOf(strings(said.get("edges")));
    }
    assertThat(PathHazard.values())
        .extracting(PathHazard::word)
        .containsExactlyElementsOf(strings(paths.get("profiles").get("portable").get("hazards")));
    assertThat(PathHazard.DEVICES).containsExactlyElementsOf(strings(paths.get("devices")));
    assertThat(PathHazard.IGNORABLES)
        .containsExactlyElementsOf(pointsAsText(paths.get("ignorables")));
    var letters = paths.get("letters").valueStream().toList();
    assertThat(PathHazard.COMPOSED)
        .containsExactlyElementsOf(
            letters.stream().map(letter -> fromHex(text(letter.get("nfc")))).toList());
    assertThat(PathHazard.DECOMPOSED)
        .containsExactlyElementsOf(
            letters.stream().map(letter -> fromHex(text(letter.get("nfd")))).toList());
    assertThat(PathHazard.LONGEST).isEqualTo(paths.get("longest").asInt());
  }

  /** Each of {@code hex}'s code points as a one-character string. */
  private static List<String> pointsAsText(JsonNode hex) {
    return strings(hex).stream().map(ContractTest::fromHex).toList();
  }

  /** The text of code points written in hex, separated by spaces: {@code "0065 0301"}. */
  private static String fromHex(String points) {
    var out = new StringBuilder();
    for (var point : points.split(" ", -1)) {
      out.appendCodePoint(Integer.parseInt(point, 16));
    }
    return out.toString();
  }

  @Test
  void eachGoldenSerialIsJavasSerial() {
    var golden = CONTRACT.get("calendar").get("serials").get("golden");
    for (var system : golden.propertyNames()) {
      for (var pair : golden.get(system).values()) {
        var at = java.time.LocalDateTime.parse(text(pair.get("at")));
        assertThat(Serials.of(at, io.proptastic.serials.Serial.valueOf(system)))
            .as("%s's serial of %s", system, at)
            .isEqualTo(pair.get("serial").asDouble());
      }
    }
  }

  /** An edition never binds what an absent difference says it lacks (decision 86). */
  @Test
  void noPublicNameBindsAnAbsentItem() {
    var lacked = new TreeSet<String>();
    for (var difference : absentFor(EDITION)) {
      for (var item : items(difference)) {
        var parts = ITEM.matcher(item);
        if (parts.matches() && parts.group("kind").equals("word")) {
          lacked.add(parts.group("name"));
        }
      }
    }
    lacked.retainAll(publicNames());
    assertThat(lacked).as("words Java's absent differences say it lacks, which it has").isEmpty();
  }

  /** Every word a substitute names is one of the contract's, and Java has each it can build. */
  @Test
  void everySubstitutesWordsExist() {
    var shared = new TreeSet<>(words(CONTRACT.get("words"), "word"));
    shared.addAll(registered("word", true));
    shared.addAll(registered("word", false));
    var call = Pattern.compile("(?<![A-Za-z_.])(?<name>[a-z][A-Za-z]*)\\(");
    for (var difference : CONTRACT.get("differences").values()) {
      if (!absent(difference)) {
        continue;
      }
      var named = call.matcher(text(difference.get("substitute")));
      while (named.find()) {
        var word = named.group("name");
        assertThat(shared)
            .as("%s's substitute names %s", text(difference.get("id")), word)
            .contains(word);
        boolean java = strings(difference.get("editions")).contains(EDITION);
        if (java && !planned().contains(word)) {
          assertThat(publicNames()).as("Java's %s", word).contains(word);
        }
      }
    }
  }

  /** Each scalar row has, for each edition, a type or an absent difference that lists it. */
  @Test
  void everyScalarRowHasATypeOrAnAbsentIdPerEdition() {
    for (var row : CONTRACT.get("scalars").get("rows").values()) {
      var scalar = text(row.get("scalar"));
      for (var edition : editions()) {
        var entry = row.get(edition);
        assertThat(entry).as("%s's %s", scalar, edition).isNotNull();
        if (entry.has("absent")) {
          var id = text(entry.get("absent"));
          var lists =
              absentFor(edition).stream()
                  .anyMatch(difference ->
                      text(difference.get("id")).equals(id)
                          && items(difference).contains("scalar:" + scalar));
          assertThat(lists).as("%s's %s: %s lists scalar:%s", scalar, edition, id, scalar).isTrue();
        } else {
          assertThat(text(entry.get("type"))).as("%s's %s type", scalar, edition).isNotBlank();
        }
      }
    }
  }

  /**
   * Each named alphabet is Java's constant of that name, character for character, and the
   * whitespace and line breaks {@code nonBlank()} and {@code singleLine()} know are the contract's
   * (decision 96).
   */
  @Test
  void theAlphabetsWhitespaceAndLineBreaksAreTheContracts() throws ReflectiveOperationException {
    var strings = CONTRACT.get("strings");
    var names = new TreeSet<String>();
    for (var entry : strings.get("alphabets").properties()) {
      names.add(entry.getKey());
      var constant = Proptastic.class.getField(entry.getKey()).get(null);
      assertThat(constant).as("Proptastic.%s", entry.getKey()).isEqualTo(text(entry.getValue()));
    }
    var constants = new TreeSet<String>();
    for (var field : Proptastic.class.getFields()) {
      if (field.getType() == String.class && Modifier.isStatic(field.getModifiers())) {
        constants.add(field.getName());
      }
    }
    assertThat(constants).as("Proptastic's alphabets").isEqualTo(names);
    assertThat(points(strings.get("whitespace"))).isEqualTo(StringDomain.WHITESPACE);
    assertThat(points(strings.get("lineBreaks"))).isEqualTo(StringDomain.LINE_BREAKS);
  }

  private static int[] points(JsonNode hex) {
    return strings(hex).stream().mapToInt(point -> Integer.parseInt(point, 16)).toArray();
  }

  /**
   * The letters a near draw swaps the case of are the contract's table: its Unicode version, its
   * count and the SHA-256 of its lines, which every edition holds its own copy to (decision 171).
   */
  @Test
  void theCaseTableIsTheContracts() throws Exception {
    var pairs = CONTRACT.get("strings").get("casePairs");
    assertThat(text(pairs.get("unicode"))).isEqualTo(CasePairs.UNICODE);
    String table;
    try (var in =
        java.util.Objects.requireNonNull(CasePairs.class.getResourceAsStream("case-pairs.txt"))) {
      table = new String(in.readAllBytes(), StandardCharsets.US_ASCII);
    }
    var lines = new StringBuilder();
    table
        .lines()
        .filter(line -> !line.startsWith("#"))
        .forEach(line -> lines.append(line).append('\n'));
    var digest =
        MessageDigest.getInstance("SHA-256")
            .digest(lines.toString().getBytes(StandardCharsets.US_ASCII));
    assertThat(HexFormat.of().formatHex(digest)).isEqualTo(text(pairs.get("sha256")));
    assertThat(CasePairs.count()).isEqualTo(pairs.get("count").asInt());
  }

  /**
   * The Unicode version escaping follows is the contract's, and each golden character is escaped,
   * or not, as it says, in a value, a pin line and an event alike, whatever the JDK (decision 101).
   */
  @Test
  void eachGoldenEscapeIsTheContracts() {
    var escaping = CONTRACT.get("escaping");
    assertThat(text(escaping.get("unicode"))).isEqualTo(io.proptastic.core.Escaped.UNICODE);
    for (var golden : escaping.get("golden").values()) {
      int point = Integer.parseInt(text(golden.get("point")), 16);
      boolean escaped = golden.get("escaped").asBoolean();
      var shown = io.proptastic.core.Show.quoted(new String(Character.toChars(point)));
      var event = io.proptastic.core.Events.json(new String(Character.toChars(point)));
      assertThat(shown.startsWith("\"\\u"))
          .as("U+%s shown %s", text(golden.get("point")), shown)
          .isEqualTo(escaped);
      assertThat(event.startsWith("\"\\u"))
          .as("U+%s in an event %s", text(golden.get("point")), event)
          .isEqualTo(escaped);
    }
  }

  /**
   * A line feed, a tab and a carriage return take their short escape in a value, a pin line and an
   * event alike, never the {@code \\u} form javac reads as a line break (decision 17).
   */
  @Test
  void eachShortEscapeIsTheContracts() {
    for (var golden : CONTRACT.get("escaping").get("short").values()) {
      int point = Integer.parseInt(text(golden.get("point")), 16);
      var character = new String(Character.toChars(point));
      var quoted = "\"" + text(golden.get("escape")) + "\"";
      assertThat(io.proptastic.core.Show.quoted(character)).isEqualTo(quoted);
      assertThat(io.proptastic.core.Events.json(character)).isEqualTo(quoted);
    }
  }

  /** Each Java type in the scalar table is drawn by {@code any(…)}, as its row says. */
  @Test
  void javasScalarTypesAreDrawnByType() throws ClassNotFoundException {
    for (var row : CONTRACT.get("scalars").get("rows").values()) {
      var java = row.get(EDITION);
      if (java.has("type")) {
        var type = javaType(text(java.get("type")));
        var drawn = Proptastic.any(type);
        var value = new Source(Choices.replay(TypedChoices.untyped())).draw(drawn);
        assertThat(value).as("%s drawn by type", type).isNotNull();
      }
    }
  }

  private static Class<?> javaType(String name) throws ClassNotFoundException {
    return switch (name) {
      case "byte" -> byte.class;
      case "short" -> short.class;
      case "int" -> int.class;
      case "long" -> long.class;
      case "float" -> float.class;
      case "double" -> double.class;
      case "char" -> char.class;
      default -> Class.forName(name);
    };
  }

  /** The absent differences that name {@code edition}. */
  private static List<JsonNode> absentFor(String edition) {
    var out = new ArrayList<JsonNode>();
    for (var difference : CONTRACT.get("differences").values()) {
      if (absent(difference) && strings(difference.get("editions")).contains(edition)) {
        out.add(difference);
      }
    }
    return out;
  }

  private static boolean absent(JsonNode difference) {
    return !each(difference) && text(difference.get("kind")).equals("absent");
  }

  /**
   * Each golden wide choice is what {@code bigIntegers()} over its range writes for its value, and
   * reads back as it (decision 87): the same choices Rust's {@code i128} and {@code u128} draw.
   */
  @Test
  void eachGoldenWideChoiceIsWhatBigIntegersWrite() {
    for (var example : COUNTEREXAMPLES.get("choices").get("examples").values()) {
      var wide = example.get("wide");
      if (wide == null) {
        continue;
      }
      var domain =
          Proptastic.bigIntegers()
              .atLeast(new java.math.BigInteger(text(wide.get("atLeast"))))
              .atMost(new java.math.BigInteger(text(wide.get("atMost"))));
      var choices = Choices.replay(TypedChoices.parse(text(example.get("text"))));
      assertThat(new Source(choices).draw(domain))
          .as("%s read back", text(example.get("text")))
          .isEqualTo(new java.math.BigInteger(text(wide.get("value"))));
      assertThat(choices.drawn().toString())
          .as("the choices %s write", text(wide.get("value")))
          .isEqualTo(text(example.get("text")));
    }
  }

  /**
   * The words of modules in jars of their own, which each jar's own contract test holds:
   * proptastic-internet's {@code InternetContractTest} (decision 94).
   */
  private static Set<String> inOtherJars() {
    var names = new TreeSet<String>();
    for (var word : CONTRACT.get("words").values()) {
      if (word.has("module") && OTHER_JARS.contains(text(word.get("module")))) {
        names.add(text(word.get("word")));
      }
    }
    return names;
  }

  /** The modules whose words are in a jar of their own, not the library's. */
  private static final Set<String> OTHER_JARS = Set.of("internet");

  /** The contract's words marked planned: decided, and in no edition yet (decision 78). */
  private static Set<String> planned() {
    var names = new TreeSet<String>();
    for (var word : CONTRACT.get("words").values()) {
      if (word.has("status") && text(word.get("status")).equals("planned")) {
        names.add(text(word.get("word")));
      }
    }
    return names;
  }

  @Test
  void noOtherEditionsWordIsHere() {
    var elsewhere = new TreeSet<>(registered("word", false));
    elsewhere.removeAll(registered("word", true));
    // A shared word another edition's pending difference says it lacks is still every edition's:
    // everyPublicNameIsAWordOrARegisteredDifference holds Java to having it.
    elsewhere.removeAll(words(CONTRACT.get("words"), "word"));
    elsewhere.addAll(strings(CONTRACT.get("notInV1")));
    var here = new TreeSet<>(publicNames());
    here.retainAll(elsewhere);
    assertThat(here)
        .as("names another edition's difference, or notInV1, keeps out of Java's vocabulary")
        .isEmpty();
  }

  @Test
  void theContractsTypesAreJavasAndOnlyThose() {
    var expected = new TreeSet<>(words(CONTRACT.get("types"), "type"));
    expected.addAll(registered("type", true));
    var publicTypes = publicTypes();
    assertThat(publicTypes).as("the contract's types, by simple name").containsAll(expected);
    var elsewhere = new TreeSet<>(registered("type", false));
    elsewhere.removeAll(registered("type", true));
    publicTypes.retainAll(elsewhere);
    assertThat(publicTypes).as("types another edition's difference registers").isEmpty();
  }

  @Test
  void eachCommandTakesDeclaredOptionsAndEachOptionHasACommand() {
    var commands = words(CONTRACT.get("commands"), "name");
    assertThat(commands).as("command names").doesNotHaveDuplicates();
    var options = words(CONTRACT.get("options"), "name");
    assertThat(options).as("option names").doesNotHaveDuplicates();
    var taken = new TreeSet<String>();
    for (var command : CONTRACT.get("commands").values()) {
      var name = text(command.get("name"));
      assertThat(text(command.get("synopsis"))).startsWith("proptastic " + name + " ");
      assertThat(strings(command.get("options"))).as("%s's options", name).doesNotHaveDuplicates();
      taken.addAll(strings(command.get("options")));
    }
    assertThat(options).as("options some command takes").containsExactlyInAnyOrderElementsOf(taken);
    for (var option : CONTRACT.get("options").values()) {
      var name = text(option.get("name"));
      assertThat(name).as("an option's name").matches(OPTION);
      var kind = text(option.get("kind"));
      assertThat(OPTION_KINDS).as("%s's kind", name).contains(kind);
      assertThat(option.has("value"))
          .as("%s names its value unless it's a flag", name)
          .isEqualTo(!kind.equals("flag"));
    }
  }

  @Test
  void anOptionsVariablesAreTheLibrarysSettingsOrTheClis() {
    var settings =
        Stream.of(io.proptastic.core.Setting.values()).map(setting -> setting.env()).toList();
    var cli = words(CONTRACT.get("environment"), "variable");
    assertThat(cli).as("the CLI's variables").doesNotHaveDuplicates();
    assertThat(cli)
        .as("the CLI's variables aren't the library's settings, which settings lists")
        .doesNotContainAnyElementsOf(settings);
    for (var option : CONTRACT.get("options").values()) {
      var name = text(option.get("name"));
      if (option.has("sets")) {
        var variable = text(option.get("sets")).replaceFirst("=.*", "");
        assertThat(settings).as("the setting %s sets", name).contains(variable);
      }
      var read = option.has("environment") ? strings(option.get("environment")) : List.<String>of();
      for (var variable : read) {
        assertThat(settings.contains(variable) || cli.contains(variable))
            .as("%s's variable %s is a setting or the CLI's", name, variable)
            .isTrue();
      }
    }
  }

  @Test
  void everyExitIsAnExitCodeAndEachErrorHasOne() {
    var exits = new TreeSet<String>();
    CONTRACT.get("exitCodes").propertyNames().forEach(exits::add);
    var used = new TreeSet<String>();
    for (var command : CONTRACT.get("commands").values()) {
      command.get("exits").propertyNames().forEach(used::add);
    }
    assertThat(used).as("the commands' exits").isEqualTo(exits);
    assertThat(words(CONTRACT.get("errors"), "code")).as("error codes").doesNotHaveDuplicates();
    for (var error : CONTRACT.get("errors").values()) {
      assertThat(exits).as("%s's exit", text(error.get("code"))).contains(text(error.get("exit")));
    }
  }

  @Test
  void helpsPatternsAreRegexes() {
    var top = CONTRACT.get("help").get("top");
    var command = CONTRACT.get("help").get("command");
    var patterns =
        List.of(
            top.get("first"),
            top.get("last"),
            command.get("first"),
            command.get("exits"),
            command.get("docs"));
    for (var pattern : patterns) {
      assertThat(Pattern.compile(text(pattern)).pattern()).startsWith("^");
    }
  }

  @Test
  void theStoresAreWhereTheLibraryKeepsThem() {
    var who = new TreeSet<>(words(CONTRACT.get("commands"), "name"));
    who.addAll(WHO_ELSE);
    var paths = new TreeMap<String, String>();
    for (var store : CONTRACT.get("stores").values()) {
      var name = text(store.get("store"));
      paths.put(name, text(store.get("path")));
      assertThat(Set.of("committed", "disposable")).contains(text(store.get("kept")));
      assertThat(who).as("who writes %s", name).containsAll(strings(store.get("writes")));
      assertThat(who).as("who reads %s", name).containsAll(strings(store.get("reads")));
    }
    var dir = Path.of("build");
    var failure = new io.proptastic.core.Store(dir).file("Class#test()");
    assertThat(paths.get("manifest")).startsWith(io.proptastic.core.Manifest.FILE + " ");
    assertThat(paths.get("counterexamples")).startsWith(dir.relativize(failure.getParent()) + "/");
    assertThat(paths.get("corpus"))
        .startsWith(io.proptastic.core.Setting.CORPUS.byDefault().replace("`", "") + "/");
  }

  /** The {@code .gitignore} a new {@code .proptastic/} gets is the contract's, byte for byte. */
  @Test
  void theFoldersGitignoreIsTheContracts() {
    for (var store : CONTRACT.get("stores").values()) {
      if (text(store.get("store")).equals("gitignore")) {
        assertThat(text(store.get("path")))
            .isEqualTo(io.proptastic.core.ProjectFolder.NAME + "/.gitignore");
        assertThat(text(store.get("text"))).isEqualTo(io.proptastic.core.ProjectFolder.GITIGNORE);
        return;
      }
    }
    throw new AssertionError("the contract has no gitignore store");
  }

  /**
   * Each golden name is the one every store names its property's file or folder (decision 90): a
   * counterexample's, an event's and a corpus's here, a search's kept inputs' in fuzz's worker.
   */
  @Test
  void eachGoldenNameIsEveryStores() {
    var dir = Path.of("build");
    var store = new Store(dir);
    var uses = new TreeMap<String, String>();
    for (var use : CONTRACT.get("names").get("uses").values()) {
      uses.put(text(use.get("store")), text(use.get("path")));
    }
    for (var golden : CONTRACT.get("names").get("golden").values()) {
      var property = text(golden.get("property"));
      var name = text(golden.get("name"));
      assertThat(FileName.of(property)).as(text(golden.get("what"))).isEqualTo(name);
      assertThat(dir.relativize(store.file(property)))
          .hasToString(uses.get("counterexamples").replace("<name>", name));
      assertThat(dir.relativize(Events.file(dir, property)))
          .hasToString(uses.get("events").replace("<name>", name));
      assertThat(Corpus.of(Path.of(".proptastic", "corpus"), property).dir() + "/")
          .isEqualTo(uses.get("corpus").replace("<name>", name));
    }
    assertThat(uses).containsOnlyKeys("counterexamples", "events", "corpus", "fuzz");
  }

  /** Each golden id is the store's own hash of its property and choices (decisions 52, 67). */
  @Test
  void eachGoldenIdIsTheStoresHash() {
    for (var golden : COUNTEREXAMPLES.get("ids").get("golden").values()) {
      var choices = text(golden.get("choices"));
      assertThat(Store.hash(text(golden.get("property")), choices))
          .as(text(golden.get("what")))
          .isEqualTo(text(golden.get("id")));
      assertThat(TypedChoices.parse(choices).text()).as("written as read").isEqualTo(choices);
    }
  }

  /** Each golden token is written and read as the contract has it, and no refused one is read. */
  @Test
  void eachGoldenTokenIsWrittenAndRead() {
    var tokens = COUNTEREXAMPLES.get("tokens");
    for (var golden : tokens.get("golden").values()) {
      var what = text(golden.get("what"));
      var said = text(golden.get("token"));
      var property = text(golden.get("property"));
      var choices = TypedChoices.parse(text(golden.get("choices")));
      var tzdb = golden.has("tzdb") ? text(golden.get("tzdb")) : null;
      assertThat(Token.of(property, choices, tzdb).orElseThrow().text()).as(what).isEqualTo(said);
      var read = Token.parse(said).orElseThrow();
      assertThat(read.fits(property, choices)).as(what).isTrue();
      assertThat(read.tzdb()).as(what).isEqualTo(tzdb);
    }
    for (var refused : strings(tokens.get("refused"))) {
      assertThat(Token.parse(refused)).as("\"%s\" is refused", refused).isEmpty();
    }
  }

  /**
   * Each golden corpus entry is named by the corpus's own hash of its choices, and an entry the
   * corpus adds goes in the file of that name (decision 58), so an upgrade renames none.
   */
  @Test
  void eachGoldenCorpusNameIsTheCorpusHash(@TempDir Path root) {
    var corpus = Corpus.of(root, "k");
    for (var golden : COUNTEREXAMPLES.get("corpusNames").get("golden").values()) {
      var choices = TypedChoices.parse(text(golden.get("choices")));
      var name = text(golden.get("name"));
      assertThat(Corpus.hash(choices) + ".txt").as(text(golden.get("what"))).isEqualTo(name);
      corpus.add(choices, "x", "d");
      assertThat(corpus.dir().resolve(name)).as("%s, added", name).exists();
    }
  }

  /** The golden choices draw what each golden says, so the cases are the ones they name. */
  @Test
  void theGoldenChoicesDrawWhatTheySay() {
    var negatives = replayed("com.example.MathTest#subtractionUndoesAddition()");
    assertThat(negatives.draw(Proptastic.integers())).isEqualTo(-1);
    assertThat(negatives.draw(Proptastic.integers())).isEqualTo(Integer.MIN_VALUE);
    assertThat(replayed("com.example.NameTest#namesRoundTrip()").draw(Proptastic.strings()))
        .isEqualTo("\u00e9\n\"\ud83d\ude00");
    assertThat(
            replayed("com.example.SortTest#sortKeepsSize()")
                .draw(Proptastic.lists(Proptastic.integers())))
        .isEqualTo(List.of(0, 0));
  }

  /** The choices' text reads and writes as the contract's grammar says, and nothing else reads. */
  @Test
  void theChoicesReadAndWriteAsTheGrammarSays() {
    var choices = COUNTEREXAMPLES.get("choices");
    for (var example : choices.get("examples").values()) {
      var said = text(example.get("text"));
      var read = TypedChoices.parse(said);
      assertThat(unsigned(read.values()))
          .as("%s's values", said)
          .isEqualTo(strings(example.get("values")));
      assertThat(unsigned(read.bounds()))
          .as("%s's bounds", said)
          .isEqualTo(strings(example.get("bounds")));
      var writes = example.get("writes");
      assertThat(read.text())
          .as("%s written", said)
          .isEqualTo(writes == null ? said : text(writes));
    }
    for (var refused : strings(choices.get("refused"))) {
      assertThatThrownBy(() -> TypedChoices.parse(refused))
          .as("\"%s\" is refused", refused)
          .isInstanceOf(IllegalArgumentException.class);
    }
  }

  /** The span labels are the contract's, in its order: each kind of draw's (decision 108). */
  @Test
  void theSpanLabelsAreTheContracts() {
    var labels = new ArrayList<String>();
    for (var label : COUNTEREXAMPLES.get("spans").get("labels").values()) {
      labels.add(text(label.get("label")));
    }
    assertThat(labels)
        .isEqualTo(Arrays.stream(Spans.Label.values()).map(Spans.Label::word).toList());
  }

  /**
   * Each golden span tree is what its domain draws from its choices, as a property's one draw
   * (decision 108), and the text reads as the contract's grammar says.
   */
  @Test
  void eachGoldenSpanTreeIsWhatItsDomainDraws() {
    var span = Pattern.compile("[a-z]+\\[(?:0|[1-9][0-9]*),(?:0|[1-9][0-9]*)\\)[{} ]*");
    for (var example : COUNTEREXAMPLES.get("spans").get("examples").values()) {
      var choices = text(example.get("choices"));
      var replay = Choices.spanned(TypedChoices.parse(choices));
      new Source(replay).draw(Spans.Label.DRAW, SPANNED.get(text(example.get("domain"))));
      var drawn = replay.drawn();
      assertThat(drawn.text()).as("%s draws all its choices", choices).isEqualTo(choices);
      assertThat(drawn.spans().text())
          .as("%s from %s", text(example.get("domain")), choices)
          .isEqualTo(text(example.get("spans")))
          .matches("(?:" + span.pattern() + ")+");
    }
  }

  /** The domains the golden span trees name, as Java writes each. */
  private static final java.util.Map<String, Domain<?>> SPANNED =
      java.util.Map.ofEntries(
          java.util.Map.entry("lists(integers())", Proptastic.lists(Proptastic.integers())),
          java.util.Map.entry(
              "lists(integers()).ofSize(atLeast(1))",
              Proptastic.lists(Proptastic.integers())
                  .ofSize(io.proptastic.bounds.Bounds.atLeast(1))),
          java.util.Map.entry(
              "lists(lists(integers()))",
              Proptastic.lists(Proptastic.lists(Proptastic.integers()))),
          java.util.Map.entry("sets(integers())", Proptastic.sets(Proptastic.integers())),
          java.util.Map.entry(
              "maps(integers(), strings())",
              Proptastic.maps(Proptastic.integers(), Proptastic.strings())),
          java.util.Map.entry("strings()", Proptastic.strings()),
          java.util.Map.entry(
              "domain(integers(), strings(), constructor)",
              Proptastic.domain(Proptastic.integers(), Proptastic.strings(), List::of)),
          java.util.Map.entry(
              "oneOf(integers(), strings())",
              Proptastic.<Object>oneOf(Proptastic.integers(), Proptastic.strings())),
          java.util.Map.entry("optionals(integers())", Proptastic.optionals(Proptastic.integers())),
          java.util.Map.entry(
              "integers().filter(even)", Proptastic.integers().filter(number -> number % 2 == 0)),
          java.util.Map.entry(
              "recursive(integers(), inner -> domain(inner, inner, sum))",
              Proptastic.recursive(
                  Proptastic.integers(), inner -> Proptastic.domain(inner, inner, Integer::sum))),
          java.util.Map.entry(
              "recursive(1, (left, inner) -> left == 0 ? integers() : inner(left - 1))",
              Proptastic.<Integer, Integer>recursive(
                  1, (left, inner) -> left == 0 ? Proptastic.integers() : inner.apply(left - 1))),
          java.util.Map.entry(
              "steps(start).step(\"add\", integers(), add).step(\"clear\", clear)",
              Proptastic.steps(StringBuilder::new)
                  .step("add", Proptastic.integers(), (text, number) -> text.append(number))
                  .step("clear", text -> text.setLength(0))
                  .script()
                  .runs()));

  /** The source that replays the golden choices of {@code property}. */
  private static Source replayed(String property) {
    for (var golden : COUNTEREXAMPLES.get("ids").get("golden").values()) {
      if (text(golden.get("property")).equals(property)) {
        return new Source(Choices.replay(TypedChoices.parse(text(golden.get("choices")))));
      }
    }
    throw new AssertionError("no golden id for " + property);
  }

  private static List<String> unsigned(long[] numbers) {
    return Arrays.stream(numbers).mapToObj(Long::toUnsignedString).toList();
  }

  @Test
  void vocabularyNamesEveryCommandAndOption() throws IOException {
    var vocabulary = Files.readString(VOCABULARY, StandardCharsets.UTF_8);
    var missing = new TreeSet<String>();
    Stream.concat(
            words(CONTRACT.get("commands"), "name").stream().map(name -> "proptastic " + name),
            words(CONTRACT.get("options"), "name").stream())
        .filter(name -> !quoted(vocabulary, name))
        .forEach(missing::add);
    assertThat(missing)
        .as("the CLI's commands and options VOCABULARY.md doesn't show in `code`: add them there")
        .isEmpty();
  }

  @Test
  void theSizeBoundsLiveInThePackageTheContractNames() {
    assertThat(registered("package", true))
        .containsExactly(io.proptastic.bounds.Bounds.class.getPackageName());
  }

  @Test
  void vocabularyNamesEveryWordInEachEditionsCasing() throws IOException {
    var vocabulary = Files.readString(VOCABULARY, StandardCharsets.UTF_8);
    var missing = new TreeSet<String>();
    var shared =
        Stream.concat(
            words(CONTRACT.get("words"), "word").stream(),
            words(CONTRACT.get("types"), "type").stream());
    shared.filter(word -> !quoted(vocabulary, word)).forEach(missing::add);
    for (var difference : CONTRACT.get("differences").values()) {
      if (each(difference) || text(difference.get("kind")).equals("pending")) {
        continue; // bound per edition, or not decided, so not in VOCABULARY.md yet
      }
      for (var item : items(difference)) {
        var parts = ITEM.matcher(item);
        if (!parts.matches()
            || parts.group("kind").equals("package")
            || parts.group("kind").equals("scalar")) {
          continue;
        }
        for (var edition : strings(difference.get("editions"))) {
          var name = cased(parts.group("name"), edition, parts.group("kind"));
          if (!quoted(vocabulary, name)) {
            missing.add(name + " (" + edition + ", " + text(difference.get("id")) + ")");
          }
        }
      }
    }
    assertThat(missing)
        .as("the contract's names VOCABULARY.md doesn't show in `code`: add them there")
        .isEmpty();
  }

  /** The names of the items of type {@code kind} in differences that do, or don't, include Java. */
  private static Set<String> registered(String kind, boolean forJava) {
    var names = new LinkedHashSet<String>();
    for (var difference : CONTRACT.get("differences").values()) {
      if (each(difference)
          || absent(difference)
          || strings(difference.get("editions")).contains(EDITION) != forJava) {
        continue;
      }
      for (var item : items(difference)) {
        var parts = ITEM.matcher(item);
        if (parts.matches() && parts.group("kind").equals(kind)) {
          names.add(parts.group("name"));
        }
      }
    }
    return names;
  }

  /** Every public method name a property's author can write. */
  private static Set<String> publicNames() {
    var names = new TreeSet<String>();
    for (var type : authorsClasses()) {
      var components =
          type.isRecord()
              ? Stream.of(type.getRecordComponents()).map(component -> component.getName()).toList()
              : List.<String>of();
      for (Method method : type.getDeclaredMethods()) {
        if (Modifier.isPublic(method.getModifiers())
            && !method.isSynthetic()
            && !method.isBridge()
            && !components.contains(method.getName())
            && !(type.isEnum() && ENUMS.contains(method.getName()))
            && !isObjectMethod(method)) {
          names.add(method.getName());
        }
      }
    }
    return names;
  }

  /** The simple names of every public type in the author's packages, and PropertyFailure's. */
  private static Set<String> publicTypes() {
    var names = new TreeSet<String>();
    for (var type : classes()) {
      if (Modifier.isPublic(type.getModifiers())) {
        names.add(type.getSimpleName());
      }
    }
    names.add(io.proptastic.core.PropertyFailure.class.getSimpleName());
    return names;
  }

  private static boolean isObjectMethod(Method method) {
    return switch (method.getName()) {
      case "toString", "hashCode" -> method.getParameterCount() == 0;
      case "equals" -> method.getParameterCount() == 1;
      default -> false;
    };
  }

  /** The public classes an author calls: every public type but the interfaces lambdas implement. */
  private static List<Class<?>> authorsClasses() {
    return classes().stream()
        .filter(type -> Modifier.isPublic(type.getModifiers()) && !type.isInterface())
        .toList();
  }

  /** Every class in the author's packages, nested ones too, as compiled. */
  private static List<Class<?>> classes() {
    var root = compiled();
    var out = new ArrayList<Class<?>>();
    for (var pkg : PACKAGES) {
      var dir = root.resolve(pkg.replace('.', '/'));
      try (var files = Files.list(dir)) {
        for (var file : files.map(Path::getFileName).map(Path::toString).sorted().toList()) {
          if (file.endsWith(".class") && !file.equals("package-info.class")) {
            out.add(load(pkg + "." + file.substring(0, file.length() - ".class".length())));
          }
        }
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }
    return out;
  }

  private static Path compiled() {
    try {
      return Path.of(Proptastic.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    } catch (URISyntaxException e) {
      throw new IllegalStateException(e);
    }
  }

  private static Class<?> load(String name) {
    try {
      return Class.forName(name, false, Proptastic.class.getClassLoader());
    } catch (ClassNotFoundException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Whether {@code text} shows {@code name} inside a `code` span, as a whole word. */
  private static boolean quoted(String text, String name) {
    var inCode = Pattern.compile("`[^`\\n]*(?<![A-Za-z_])" + Pattern.quote(name) + "(?![A-Za-z_])");
    return inCode.matcher(text).find();
  }

  /** A word as {@code edition} writes it: snake_case in Rust, camelCase elsewhere. */
  private static String cased(String name, String edition, String kind) {
    var casing = text(CONTRACT.get("casing").get(edition));
    if (!kind.equals("word") || !casing.equals("snake_case")) {
      return name;
    }
    return name.replaceAll("(?<lower>[a-z0-9])(?<upper>[A-Z])", "${lower}_${upper}")
        .toLowerCase(Locale.ROOT);
  }

  /** The editions the contract has a slot for, in order. */
  private static List<String> editions() {
    var names = new ArrayList<String>();
    CONTRACT.get("editions").propertyNames().forEach(names::add);
    return names;
  }

  /** Whether {@code difference} is one every edition binds, in its {@code bindings}. */
  private static boolean each(JsonNode difference) {
    var each = difference.get("each");
    return each != null && each.asBoolean();
  }

  private static List<String> items(JsonNode difference) {
    var items = difference.get("items");
    return items == null ? List.of() : strings(items);
  }

  private static List<String> words(JsonNode array, String field) {
    return StreamSupport.stream(array.values().spliterator(), false)
        .map(entry -> text(entry.get(field)))
        .toList();
  }

  private static List<String> strings(JsonNode array) {
    return StreamSupport.stream(array.values().spliterator(), false)
        .map(ContractTest::text)
        .toList();
  }

  private static String text(JsonNode node) {
    return node.asString();
  }

  private static JsonNode read() {
    try {
      return JsonMapper.shared().readTree(Files.readString(CONTRACT_FILE, StandardCharsets.UTF_8));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
