package io.proptastic;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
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
 */
class ContractTest {
  private static final String EDITION = "java";
  private static final Path CONTRACT_FILE = Path.of("contract/v1.json");
  private static final Path VOCABULARY = Path.of("VOCABULARY.md");
  private static final JsonNode CONTRACT = read();
  private static final Set<String> KINDS = Set.of("language", "output", "pending");
  private static final Set<String> STATUSES = Set.of("kept", "pending", "planned");
  private static final Pattern ITEM = Pattern.compile("(?<kind>word|type|package):(?<name>.+)");
  private static final List<String> PACKAGES = List.of("io.proptastic", "io.proptastic.bounds");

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
      assertThat(editions).as("%s's editions", id).containsAll(strings(difference.get("editions")));
      for (var item : items(difference)) {
        assertThat(ITEM.matcher(item).matches())
            .as("%s's item %s is word:, type: or package:", id, item)
            .isTrue();
      }
    }
    assertThat(ids).as("difference ids").doesNotHaveDuplicates();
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
  void noOtherEditionsWordIsHere() {
    var elsewhere = new TreeSet<>(registered("word", false));
    elsewhere.removeAll(registered("word", true));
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
        if (!parts.matches() || parts.group("kind").equals("package")) {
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
      if (each(difference) || strings(difference.get("editions")).contains(EDITION) != forJava) {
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
