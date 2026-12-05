package io.proptastic.agent.classfile;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.instruction.ArrayStoreInstruction;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;

/**
 * Which array stores fill an array the method has only just made, and so need no point: javac's
 * array initializers and varargs arrays, and nothing a store could reach another thread through.
 */
class FreshTest {
  /** The shapes javac writes, compiled as they are. */
  @SuppressWarnings("unused") // read as bytes, never run
  static final class Shapes {
    final int[] counts = new int[1];

    String varargs(String first, String second) {
      return String.join(",", first, second);
    }

    int[] initialized(int second) {
      return new int[] {1, second};
    }

    void shared(int count) {
      counts[0] = count;
    }

    int[] throughALocal(int count) {
      var made = new int[1];
      made[0] = count;
      return made;
    }

    int[] computed(int count) {
      return new int[] {count + 1};
    }
  }

  /** For each array store in {@code method}, in order, whether it fills a fresh array. */
  private static List<Boolean> fills(String method) throws IOException {
    byte[] bytes;
    try (var in = Shapes.class.getResourceAsStream("FreshTest$Shapes.class")) {
      bytes = Objects.requireNonNull(in).readAllBytes();
    }
    var model =
        ClassFile.of().parse(bytes).methods().stream()
            .filter(each -> each.methodName().equalsString(method))
            .findFirst()
            .orElseThrow();
    var fresh = new Fresh();
    var stores = new ArrayList<Boolean>();
    for (var element : model.code().orElseThrow()) {
      boolean fills = fresh.fills(element);
      if (element instanceof ArrayStoreInstruction) {
        stores.add(fills);
      }
    }
    return stores;
  }

  @Test
  void aVarargsArrayAndAnInitializerAreFilledWithNoPoint() throws IOException {
    assertThat(fills("varargs")).containsExactly(true, true);
    assertThat(fills("initialized")).containsExactly(true, true);
  }

  @Test
  void aStoreIntoAFieldsArrayIsPointed() throws IOException {
    assertThat(fills("shared")).containsExactly(false);
  }

  @Test
  void whatTheSimplePatternCantFollowIsPointed() throws IOException {
    // a local can be read by anything later, and a value worked out can be anything
    assertThat(fills("throughALocal")).containsExactly(false);
    assertThat(fills("computed")).containsExactly(false);
  }
}
