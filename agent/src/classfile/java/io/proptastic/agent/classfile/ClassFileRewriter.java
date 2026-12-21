package io.proptastic.agent.classfile;

import io.proptastic.agent.Rewriter;
import io.proptastic.agent.Scope;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassHierarchyResolver;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.MethodTransform;
import java.lang.reflect.AccessFlag;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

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
  public byte[] rewrite(byte[] bytes, Scope scope, @Nullable ClassLoader loader) {
    var files = ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(hierarchy(loader)));
    var type = files.parse(bytes);
    var finals = finalFields(type);
    var rewritten =
        files.transformClass(
            type,
            (builder, element) -> {
              if (element instanceof MethodModel method && method.code().isPresent()) {
                builder.transformMethod(
                    method, method(type, method, new Body.Context(scope, finals)));
              } else {
                builder.with(element);
              }
            });
    System.setProperty(Probed.COUNT, Long.toString(Probed.ADDED.get()));
    return rewritten;
  }

  /**
   * Where the stack maps' types come from: each class's file, read through the loader defining the
   * class rewritten, then the system loader, which has the JDK's. Never by loading the class, the
   * JDK's default: a class loaded from inside the loading of another can need that one, as a
   * subclass a method makes does, and the loader then defines it a second time, a {@code
   * LinkageError}.
   */
  private static ClassHierarchyResolver hierarchy(@Nullable ClassLoader loader) {
    var system = ClassHierarchyResolver.ofResourceParsing(ClassLoader.getSystemClassLoader());
    var files = loader == null ? system : ClassHierarchyResolver.ofResourceParsing(loader);
    return files.orElse(system).cached();
  }

  /** The class's own final fields, by name: they never change once made, so need no point. */
  private static Set<String> finalFields(ClassModel type) {
    return type.fields().stream()
        .filter(field -> field.flags().has(AccessFlag.FINAL))
        .map(field -> field.fieldName().stringValue())
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * The code of {@code name}, its class, name and descriptor, with what the scope adds: switch
   * points, coverage probes, or both.
   */
  private static java.lang.classfile.CodeTransform transform(
      String name, java.lang.classfile.CodeModel code, Body.Shape shape, Body.Context context) {
    var scope = context.scope();
    java.lang.classfile.CodeTransform points =
        scope.adds(Scope.Mode.POINTS)
            ? new Body(shape, context)
            : java.lang.classfile.CodeTransform.ACCEPT_ALL;
    return scope.adds(Scope.Mode.COVERAGE)
        ? points.andThen(new Compared()).andThen(Probed.of(name, code))
        : points;
  }

  private static MethodTransform method(ClassModel type, MethodModel method, Body.Context context) {
    var shape = Body.Shape.of(type, method);
    return (builder, element) -> {
      boolean writesOutItsMonitor =
          shape.synchronizedMethod() && context.scope().adds(Scope.Mode.POINTS);
      if (element instanceof java.lang.classfile.AccessFlags flags && writesOutItsMonitor) {
        builder.withFlags(flags.flagsMask() & ~ClassFile.ACC_SYNCHRONIZED);
      } else if (element instanceof java.lang.classfile.CodeModel code) {
        var name =
            type.thisClass().asInternalName()
                + "."
                + method.methodName().stringValue()
                + method.methodType().stringValue();
        builder.transformCode(code, transform(name, code, shape, context));
      } else {
        builder.with(element);
      }
    };
  }
}
