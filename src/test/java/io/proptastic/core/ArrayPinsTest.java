package io.proptastic.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// An array of objects pins as a literal, `new String[] {null, "a"}`, when each element has a
/// source form, nulls and nested arrays included; else the pin line is the seed's. Each pin is
/// compiled back to a value equal to the one that failed.
class ArrayPinsTest {
  @TempDir Path dir;

  private static final Show HERE = Show.in(ArrayPinsTest.class);

  private static Optional<String> pin(Object value) {
    return HERE.example(new Object[] {value}, 1_000);
  }

  @Test
  void aRecordHoldingAnArrayOfNullsPinsAsALiteral() {
    assertEquals(
        Optional.of(".example(new Tagged(new String[] {null, null}))"),
        pin(new Tagged(new String[] {null, null})));
  }

  @Test
  void eachElementIsSourceANullAndANestedArrayIncluded() {
    assertEquals(
        Optional.of(".example(new String[] {null, \"a\"})"), pin(new String[] {null, "a"}));
    assertEquals(
        Optional.of(".example(new String[][] {new String[] {\"a\"}, null})"),
        pin(new String[][] {{"a"}, null}));
    assertEquals(Optional.of(".example(new Integer[] {1, null})"), pin(new Integer[] {1, null}));
    assertEquals(
        Optional.of(".example(new int[][] {new int[] {1, -1}, new int[] {}})"),
        pin(new int[][] {{1, -1}, {}}));
    assertEquals(Optional.of(".example(new Object[] {})"), pin(new Object[] {}));
  }

  @Test
  void anArrayOfANestedTypeIsNamedFromItsTopLevelClass() {
    assertEquals(
        Optional.of("new Thread.State[] {Thread.State.NEW}"),
        Show.source(new Thread.State[] {Thread.State.NEW}));
  }

  @Test
  void anElementWithNoSourceFormLeavesTheSeedToPinIt() {
    assertEquals(Optional.empty(), pin(new Object[] {"a", new Object()}));
    assertEquals(Optional.empty(), pin(new Object[][] {{new Object()}}));
  }

  @Test
  void anArrayOfATypeWithNoNameLeavesTheSeedToPinIt() {
    var anonymous =
        new Runnable() {
          @Override
          public void run() {}
        };
    Runnable lambda = () -> {};
    // each holds a null, which has a source form, so only the type's name is wanting
    assertEquals(Optional.empty(), pin(nullsOf(anonymous.getClass())));
    assertEquals(Optional.empty(), pin(nullsOf(lambda.getClass())));
    assertEquals(Optional.empty(), pin(nullsOf(nullsOf(lambda.getClass()).getClass())));
    assertEquals(Optional.of(".example(new Runnable[] {null})"), pin(nullsOf(Runnable.class)));
  }

  /// An array of `type` holding one null.
  private static Object nullsOf(Class<?> type) {
    return java.lang.reflect.Array.newInstance(type, 1);
  }

  @Test
  void everyArrayPinCompilesToAnEqualValue() throws Exception {
    var values =
        new Object[] {
          new String[] {null, null},
          new String[] {null, "a\n"},
          new String[][] {{"a"}, null, {}},
          new Integer[] {1, null, Integer.MIN_VALUE},
          new Long[] {4_294_967_295L},
          new int[][] {{1, -1}, {}},
          new Object[] {"a", 1, List.of(2), new byte[] {1, -1}, Optional.empty()},
          new Thread.State[] {Thread.State.NEW, null},
        };
    var pinned = pasted("PastedArrays", Arrays.asList(values));
    assertTrue(Arrays.deepEquals(values, pinned), () -> Arrays.deepToString(pinned));
  }

  @Test
  void aRecordsPinnedArrayCompilesToAnEqualArray() throws Exception {
    var pinned = pasted("PastedRecord", List.of(new Tagged(new String[] {null, null})));
    var tags = ((Tagged) pinned[0]).tags();
    assertTrue(Arrays.deepEquals(new String[] {null, null}, tags), Arrays.toString(tags));
  }

  /// Each of `values` pinned, pasted into an array initializer of a class `name` in this package,
  /// compiled against the test classes and run.
  private Object[] pasted(String name, List<Object> values) throws Exception {
    var items = new StringBuilder();
    for (var value : values) {
      items.append("      ").append(Show.source(value).orElseThrow()).append(",\n");
    }
    var source =
        "package io.proptastic.core;\nimport java.util.*;\n"
            + "public class "
            + name
            + " implements java.util.function.Supplier<Object[]> {\n"
            + "  public Object[] get() {\n    return new Object[] {\n"
            + items
            + "    };\n  }\n}\n";
    var file = Files.writeString(dir.resolve(name + ".java"), source);
    var errors = new ByteArrayOutputStream();
    int status =
        ToolProvider.getSystemJavaCompiler()
            .run(null, null, errors, "-d", dir.toString(), "-cp", classPath(), file.toString());
    assertEquals(0, status, () -> source + errors.toString(StandardCharsets.UTF_8));
    // defined beside this class, so the package-private types it names are the ones it reaches
    var bytes = Files.readAllBytes(dir.resolve("io/proptastic/core/" + name + ".class"));
    var pasted = MethodHandles.lookup().defineClass(bytes).getConstructor().newInstance();
    return supplied(pasted);
  }

  /// The test's class path, and wherever `Tagged` was loaded from, as a test runner may load it
  /// from a folder of its own.
  private static String classPath() throws Exception {
    var tagged = Path.of(Tagged.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    return System.getProperty("java.class.path") + java.io.File.pathSeparator + tagged;
  }

  @SuppressWarnings("unchecked") // the class compiled above is a Supplier of exactly that
  private static Object[] supplied(Object pasted) {
    return ((Supplier<Object[]>) pasted).get();
  }
}
