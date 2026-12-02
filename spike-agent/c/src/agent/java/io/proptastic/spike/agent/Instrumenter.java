package io.proptastic.spike.agent;

import java.lang.classfile.AccessFlags;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeModel;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.Label;
import java.lang.classfile.MethodModel;
import java.lang.classfile.MethodTransform;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.MonitorInstruction;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.util.List;
import java.util.Map;

/**
 * SPIKE (option C): rewrites one class with the JDK's own ClassFile API (java.lang.classfile, JDK
 * 24+), no ASM. In its methods:
 *
 * <ul>
 *   <li>a point before every read or write of a field of the instrumented packages' classes;
 *   <li>{@code monitorenter} and {@code monitorexit} told to proptastic first, and a synchronized
 *       method turned into the same thing written out, so a monitor another thread holds makes
 *       this one wait while another runs;
 *   <li>calls to a {@code Lock} or {@code Condition} sent to proptastic's {@code Points} instead;
 *   <li>a point before every other call into {@code java.util.concurrent}: atomics, concurrent
 *       collections.
 * </ul>
 */
final class Instrumenter {
  private static final ClassDesc POINTS = ClassDesc.of("io.proptastic.Points");
  private static final ClassDesc LOCK = ClassDesc.of("java.util.concurrent.locks.Lock");
  private static final ClassDesc CONDITION = ClassDesc.of("java.util.concurrent.locks.Condition");
  private static final ClassDesc TIME_UNIT = ClassDesc.of("java.util.concurrent.TimeUnit");
  private static final MethodTypeDesc WHERE =
      MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_String);
  private static final MethodTypeDesc ON_OBJECT =
      MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_Object);

  /** Lock and condition methods, by name and descriptor, to the Points method that replaces it. */
  private static final Map<String, MethodTypeDesc> REDIRECTED =
      Map.ofEntries(
          Map.entry("lock()V", MethodTypeDesc.of(ConstantDescs.CD_void, LOCK)),
          Map.entry("lockInterruptibly()V", MethodTypeDesc.of(ConstantDescs.CD_void, LOCK)),
          Map.entry("unlock()V", MethodTypeDesc.of(ConstantDescs.CD_void, LOCK)),
          Map.entry("tryLock()Z", MethodTypeDesc.of(ConstantDescs.CD_boolean, LOCK)),
          Map.entry(
              "tryLock(JLjava/util/concurrent/TimeUnit;)Z",
              MethodTypeDesc.of(ConstantDescs.CD_boolean, LOCK, ConstantDescs.CD_long, TIME_UNIT)),
          Map.entry(
              "newCondition()Ljava/util/concurrent/locks/Condition;",
              MethodTypeDesc.of(CONDITION, LOCK)),
          Map.entry("await()V", MethodTypeDesc.of(ConstantDescs.CD_void, CONDITION)),
          Map.entry("awaitUninterruptibly()V", MethodTypeDesc.of(ConstantDescs.CD_void, CONDITION)),
          Map.entry("signal()V", MethodTypeDesc.of(ConstantDescs.CD_void, CONDITION)),
          Map.entry("signalAll()V", MethodTypeDesc.of(ConstantDescs.CD_void, CONDITION)));

  private Instrumenter() {}

  static byte[] instrument(byte[] bytes, List<String> packages) {
    var files = ClassFile.of();
    ClassModel model = files.parse(bytes);
    return files.transformClass(
        model,
        (builder, element) -> {
          if (element instanceof MethodModel method && method.code().isPresent()) {
            builder.transformMethod(method, method(model, method, packages));
          } else {
            builder.with(element);
          }
        });
  }

  private static MethodTransform method(ClassModel type, MethodModel method, List<String> packages) {
    boolean synced = (method.flags().flagsMask() & ClassFile.ACC_SYNCHRONIZED) != 0;
    boolean isStatic = (method.flags().flagsMask() & ClassFile.ACC_STATIC) != 0;
    var name = method.methodName().stringValue();
    boolean constructing = name.equals("<init>") || name.equals("<clinit>");
    var owner = type.thisClass().asSymbol();
    return (builder, element) -> {
      if (element instanceof AccessFlags flags && synced) {
        builder.withFlags(flags.flagsMask() & ~ClassFile.ACC_SYNCHRONIZED);
      } else if (element instanceof CodeModel code) {
        builder.transformCode(
            code, new Body(synced ? (isStatic ? owner : null) : null, synced, constructing, packages));
      } else {
        builder.with(element);
      }
    };
  }

  /** One method's code: its points, and its monitor when it was synchronized. */
  private static final class Body implements CodeTransform {
    private final ClassDesc staticOwner;
    private final boolean synced;
    private final boolean constructing;
    private final List<String> packages;
    private Label start;

    Body(ClassDesc staticOwner, boolean synced, boolean constructing, List<String> packages) {
      this.staticOwner = staticOwner;
      this.synced = synced;
      this.constructing = constructing;
      this.packages = packages;
    }

    @Override
    public void atStart(CodeBuilder builder) {
      if (synced) {
        loadMonitor(builder);
        builder.dup();
        builder.invokestatic(POINTS, "monitorEnter", ON_OBJECT);
        builder.monitorenter();
        start = builder.newBoundLabel();
      }
    }

    @Override
    public void accept(CodeBuilder builder, CodeElement element) {
      switch (element) {
        case FieldInstruction field when !constructing && ours(field.owner().asInternalName()) ->
            point(builder, (field.opcode() == Opcode.GETFIELD || field.opcode() == Opcode.GETSTATIC
                    ? "reads "
                    : "writes ")
                + simple(field.owner().asInternalName())
                + "."
                + field.name().stringValue());
        case MonitorInstruction monitor -> {
          builder.dup();
          builder.invokestatic(
              POINTS,
              monitor.opcode() == Opcode.MONITORENTER ? "monitorEnter" : "monitorExit",
              ON_OBJECT);
        }
        case ReturnInstruction ignored when synced -> exit(builder);
        default -> {}
      }
      if (element instanceof InvokeInstruction call && redirected(call)) {
        var key = call.name().stringValue() + call.type().stringValue();
        builder.invokestatic(POINTS, call.name().stringValue(), REDIRECTED.get(key));
        return;
      }
      if (element instanceof InvokeInstruction call && concurrent(call)) {
        point(builder, "calls " + simple(call.owner().asInternalName()) + "."
            + call.name().stringValue());
      }
      builder.with(element);
    }

    @Override
    public void atEnd(CodeBuilder builder) {
      if (synced) {
        Label end = builder.newBoundLabel();
        Label handler = builder.newBoundLabel();
        exit(builder);
        builder.athrow();
        builder.exceptionCatchAll(start, end, handler);
      }
    }

    private void exit(CodeBuilder builder) {
      loadMonitor(builder);
      builder.dup();
      builder.invokestatic(POINTS, "monitorExit", ON_OBJECT);
      builder.monitorexit();
    }

    private void loadMonitor(CodeBuilder builder) {
      if (staticOwner != null) {
        builder.ldc(staticOwner);
      } else {
        builder.aload(0);
      }
    }

    private boolean ours(String owner) {
      return packages.stream().anyMatch(owner::startsWith);
    }
  }

  private static void point(CodeBuilder builder, String where) {
    builder.ldc(where);
    builder.invokestatic(POINTS, "point", WHERE);
  }

  private static boolean redirected(InvokeInstruction call) {
    var owner = call.owner().asInternalName();
    return owner.startsWith("java/util/concurrent/locks/")
        && REDIRECTED.containsKey(call.name().stringValue() + call.type().stringValue());
  }

  private static boolean concurrent(InvokeInstruction call) {
    var owner = call.owner().asInternalName();
    return owner.startsWith("java/util/concurrent/")
        && !owner.startsWith("java/util/concurrent/locks/")
        && !call.name().stringValue().equals("<init>");
  }

  private static String simple(String internal) {
    return internal.substring(internal.lastIndexOf('/') + 1).replace('$', '.');
  }
}
