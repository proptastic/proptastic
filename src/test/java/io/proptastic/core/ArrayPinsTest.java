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

  /// A record holding an array, as a domain of records draws one.
  // a test's record may hold an array, and its pin line is what's tested here
  @SuppressWarnings("ArrayRecordComponent")
  record Names(String[] names) {}

  enum Side {
    BUY
  }

  private static final Show HERE = Show.in(ArrayPinsTest.class);

  private static Optional<String> pin(Object value) {
    return HERE.example(new Object[] {value}, 1_000);
  }

  @Test
  void aRecordHoldingAnArrayOfNullsPinsAsALiteral() {
    assertEquals(
        Optional.of(".example(new Names(new String[] {null, null}))"),
        pin(new Names(new String[] {null, null})));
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
    assertEquals(Optional.of(".example(new Side[] {Side.BUY})"), pin(new Side[] {Side.BUY}));
  }

  @Test
  void anArrayNestedInATypeIsNamedFromItsTopLevelClass() {
    assertEquals(
        Optional.of("new ArrayPinsTest.Side[] {ArrayPinsTest.Side.BUY}"),
        Show.source(new Side[] {Side.BUY}));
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
    assertEquals(Optional.empty(), pin(arrayOf(anonymous)));
    assertEquals(Optional.empty(), pin(arrayOf(lambda)));
  }

  /// An array whose component type is `element`'s own class, as `new X[] {element}` would be.
  private static Object arrayOf(Object element) {
    var array = java.lang.reflect.Array.newInstance(element.getClass(), 1);
    java.lang.reflect.Array.set(array, 0, element);
    return array;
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
          new Side[] {Side.BUY, null},
        };
    var pinned = pasted("PastedArrays", Arrays.asList(values));
    assertTrue(Arrays.deepEquals(values, pinned), () -> Arrays.deepToString(pinned));
  }

  @Test
  void aRecordsPinnedArrayCompilesToAnEqualArray() throws Exception {
    var pinned = pasted("PastedRecord", List.of(new Names(new String[] {null, null})));
    var names = ((Names) pinned[0]).names();
    assertTrue(Arrays.deepEquals(new String[] {null, null}, names), Arrays.toString(names));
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
            .run(
                null,
                null,
                errors,
                "-d",
                dir.toString(),
                "-cp",
                System.getProperty("java.class.path"),
                file.toString());
    assertEquals(0, status, () -> source + errors.toString(StandardCharsets.UTF_8));
    // defined beside this class, so the package-private types it names are the ones it reaches
    var bytes = Files.readAllBytes(dir.resolve("io/proptastic/core/" + name + ".class"));
    var pasted = MethodHandles.lookup().defineClass(bytes).getConstructor().newInstance();
    return supplied(pasted);
  }

  @SuppressWarnings("unchecked") // the class compiled above is a Supplier of exactly that
  private static Object[] supplied(Object pasted) {
    return ((Supplier<Object[]>) pasted).get();
  }
}
