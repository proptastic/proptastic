package io.proptastic;

import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.core.FirstSteps;
import io.proptastic.core.Handle;
import io.proptastic.core.Pins;
import io.proptastic.core.PropertyFailure;
import io.proptastic.core.Step;
import io.proptastic.core.ThreadSteps;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.module.ModuleDescriptor;
import java.lang.reflect.Modifier;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * What's promised from one release to the next is the public API less what {@link Internal} marks:
 * these hold the mark, the API reference and the classes to the same line.
 */
class InternalTest {
  /** The packages a test is written against, which the API reference shows. */
  private static final List<String> API = List.of("", "bounds", "serials", "paths");

  /** The types of core a test holds: what the API's own methods return, and the failure. */
  private static final Set<Class<?>> CORE_IN_THE_API =
      Set.of(PropertyFailure.class, Step.class, FirstSteps.class, ThreadSteps.class, Handle.class);

  @Test
  void whatRewrittenCodeAndFuzzsWorkerCallIsInternal() {
    for (var type : List.of(Points.class, Probes.class, Compares.class, Fuzzing.class)) {
      assertThat(type.isAnnotationPresent(Internal.class)).as(type.getSimpleName()).isTrue();
    }
  }

  @Test
  void theReferenceShowsEveryPublicTypeThatIsntInternalAndNoOther() {
    var promised = new TreeSet<String>();
    for (var pkg : API) {
      for (var type : publicTypes(pkg)) {
        if (!type.isAnnotationPresent(Internal.class)) {
          promised.add(type.getSimpleName());
        }
      }
    }
    assertThat(promised)
        .as("public types not marked @Internal, against docs/src/data/api.json")
        .isEqualTo(referenced());
  }

  @Test
  void coresTypesAreInternalButThoseTheApiHandsATest() {
    var notMarked = new TreeSet<String>();
    for (var type : publicTypes("core")) {
      if (!type.isAnnotationPresent(Internal.class)) {
        notMarked.add(type.getSimpleName());
      }
    }
    var expected = new TreeSet<String>();
    CORE_IN_THE_API.forEach(type -> expected.add(type.getSimpleName()));
    assertThat(notMarked)
        .as("io.proptastic.core's public types a test may hold: mark any other @Internal")
        .isEqualTo(expected);
  }

  @Test
  void whatIsNestedInAnInternalTypeIsInternalToo() {
    var notMarked = new TreeSet<String>();
    for (var type : publicTypes("core")) {
      if (type.isAnnotationPresent(Internal.class)) {
        for (var nested : type.getClasses()) {
          if (nested.getDeclaringClass() == type && !nested.isAnnotationPresent(Internal.class)) {
            notMarked.add(nested.getName());
          }
        }
      }
    }
    assertThat(notMarked).as("shown in the javadoc, which hides one type at a time").isEmpty();
  }

  @Test
  void theModuleExportsThePackagesATestIsWrittenAgainstAndCore() throws IOException {
    try (var in = Files.newInputStream(compiled().resolve("module-info.class"))) {
      var module = ModuleDescriptor.read(in);
      var exported = new TreeSet<String>();
      module.exports().forEach(export -> exported.add(export.source()));
      var expected = new TreeSet<>(Set.of("io.proptastic", "io.proptastic.core"));
      API.stream().skip(1).forEach(pkg -> expected.add("io.proptastic." + pkg));
      assertThat(module.name()).isEqualTo("io.proptastic");
      assertThat(exported).isEqualTo(expected);
    }
  }

  @Test
  void generatedCodesConstructorIsInternal() throws NoSuchMethodException {
    var constructor = Steps.class.getDeclaredConstructor(Supplier.class, Pins.class);
    assertThat(Modifier.isProtected(constructor.getModifiers())).isTrue();
    assertThat(constructor.isAnnotationPresent(Internal.class)).isTrue();
  }

  /** The top-level types the API reference has a page for, by simple name. */
  private static Set<String> referenced() {
    try {
      var model =
          JsonMapper.shared()
              .readTree(
                  Files.readString(Path.of("docs/src/data/api.json"), StandardCharsets.UTF_8));
      var names = new TreeSet<String>();
      for (var pkg : model.get("packages")) {
        for (var type : pkg.get("types")) {
          var name = type.get("name").asString();
          if (!name.contains(".")) {
            names.add(name);
          }
        }
      }
      return names;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** The public top-level types of {@code io.proptastic}'s subpackage {@code pkg}, as compiled. */
  private static List<Class<?>> publicTypes(String pkg) {
    var name = pkg.isEmpty() ? "io.proptastic" : "io.proptastic." + pkg;
    var dir = compiled().resolve(name.replace('.', '/'));
    try (var files = Files.list(dir)) {
      return files
          .map(file -> file.getFileName().toString())
          .filter(file -> file.endsWith(".class") && !file.contains("$"))
          .filter(file -> !file.equals("package-info.class"))
          .sorted()
          .<Class<?>>map(file -> load(name + "." + file.substring(0, file.length() - 6)))
          .filter(type -> Modifier.isPublic(type.getModifiers()))
          .toList();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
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
}
