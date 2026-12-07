package io.proptastic.agent.classfile;

import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.agent.Scope;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.InvokeInstruction;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Which of {@code Compares}' methods a rewritten comparison calls (decision 71): one with a
 * constant, as javac writes {@code bytes[0] != (byte) 0xCA}, keeps the constant alone; one of two
 * values the code computed, as {@code bytes[at] != MAGIC[at]}, keeps both.
 */
class ComparedTest {
  @Test
  void aComparisonWithAConstantKeepsTheConstantAlone() {
    // bytes.length < 6, then each of the four bytes against its constant
    assertThat(calls("codec/OtherReaders", "blockSizeSigned"))
        .containsExactly(
            "icmpConstant", "icmpConstant", "icmpConstant", "icmpConstant", "icmpConstant");
  }

  @Test
  void aComparisonOfTwoComputedValuesKeepsBoth() {
    // bytes.length < 6, at < MAGIC.length, then the byte against MAGIC[at]
    assertThat(calls("codec/HeaderReader", "read")).containsExactly("icmpConstant", "icmp", "icmp");
  }

  /** The methods of {@code Compares} that {@code method} of {@code type}, rewritten, calls. */
  private static List<String> calls(String type, String method) {
    var scope = Scope.of("codec/;coverage");
    var rewritten = new ClassFileRewriter().rewrite(bytes(type), scope, null);
    var called = new ArrayList<String>();
    for (MethodModel each : ClassFile.of().parse(rewritten).methods()) {
      if (!each.methodName().equalsString(method)) {
        continue;
      }
      each.findAttribute(java.lang.classfile.Attributes.code())
          .ifPresent(
              code -> {
                for (var element : (CodeModel) code) {
                  if (element instanceof InvokeInstruction call
                      && call.owner().asInternalName().equals("io/proptastic/Compares")) {
                    called.add(call.name().stringValue());
                  }
                }
              });
    }
    return called;
  }

  private static byte[] bytes(String name) {
    try (var in = ComparedTest.class.getClassLoader().getResourceAsStream(name + ".class")) {
      assertThat(in).as(name).isNotNull();
      return in.readAllBytes();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
