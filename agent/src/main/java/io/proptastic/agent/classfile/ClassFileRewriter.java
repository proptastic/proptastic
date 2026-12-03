package io.proptastic.agent.classfile;

import io.proptastic.agent.Rewriter;
import io.proptastic.agent.Scope;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.MethodTransform;
import java.lang.reflect.AccessFlag;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The rewriter for JDK 24 and later, on the JDK's own ClassFile API ({@code java.lang.classfile}):
 * no ASM, nothing but the JDK. Each method with code gets the switch points {@link Body} adds; a
 * synchronized one is rewritten as the same thing written out, so its monitor is told to proptastic
 * too.
 */
public final class ClassFileRewriter implements Rewriter {
  @Override
  public boolean runsOn(Runtime.Version jdk) {
    return jdk.feature() >= 24;
  }

  @Override
  public byte[] rewrite(byte[] bytes, Scope scope) {
    var files = ClassFile.of();
    var type = files.parse(bytes);
    var finals = finalFields(type);
    return files.transformClass(
        type,
        (builder, element) -> {
          if (element instanceof MethodModel method && method.code().isPresent()) {
            builder.transformMethod(method, method(type, method, new Body.Context(scope, finals)));
          } else {
            builder.with(element);
          }
        });
  }

  /** The class's own final fields, by name: they never change once made, so need no point. */
  private static Set<String> finalFields(ClassModel type) {
    return type.fields().stream()
        .filter(field -> field.flags().has(AccessFlag.FINAL))
        .map(field -> field.fieldName().stringValue())
        .collect(Collectors.toUnmodifiableSet());
  }

  private static MethodTransform method(ClassModel type, MethodModel method, Body.Context context) {
    var shape = Body.Shape.of(type, method);
    return (builder, element) -> {
      if (element instanceof java.lang.classfile.AccessFlags flags && shape.synchronizedMethod()) {
        builder.withFlags(flags.flagsMask() & ~ClassFile.ACC_SYNCHRONIZED);
      } else if (element instanceof java.lang.classfile.CodeModel code) {
        builder.transformCode(code, new Body(shape, context));
      } else {
        builder.with(element);
      }
    };
  }
}
