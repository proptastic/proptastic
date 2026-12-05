package io.proptastic.agent.classfile;

import io.proptastic.agent.Scope;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.Label;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.TypeKind;
import java.lang.classfile.instruction.ArrayLoadInstruction;
import java.lang.classfile.instruction.ArrayStoreInstruction;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.MonitorInstruction;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.util.Locale;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * One method's code with its switch points: a point before each read and write of a field of the
 * scope's classes, bar this class's final ones, and none in a constructor, where no other thread
 * sees the object yet; a point before each read and write of an array's element, bar the stores
 * that fill an array the method has only just made, and again none in a constructor; each monitor
 * told to proptastic before it's entered or left, naming the field that holds it through the
 * method's owner; a lock's, a condition's and a monitor's calls sent to proptastic; a point before
 * each other call into {@code java.util.concurrent}, and before each VarHandle access and fence;
 * and before a call that does what no point can be put inside, a hidden class defined, a field
 * handle made, a field reached by reflection, a note for the pass to say.
 */
final class Body implements CodeTransform {
  private static final MethodTypeDesc WHERE =
      MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_String);
  private static final MethodTypeDesc ON =
      MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_Object);
  private static final MethodTypeDesc ON_OWNED =
      MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_Object, ConstantDescs.CD_Object);

  /** What the rewriter knows of every method: the scope, and the class's final fields. */
  record Context(Scope scope, Set<String> finals) {}

  /**
   * What it knows of this method: its class, its name, and whether it's static, synchronized or a
   * constructor.
   */
  record Shape(
      ClassDesc owner,
      String method,
      boolean isStatic,
      boolean synchronizedMethod,
      boolean constructor) {
    static Shape of(ClassModel type, MethodModel method) {
      int flags = method.flags().flagsMask();
      var name = method.methodName().stringValue();
      return new Shape(
          type.thisClass().asSymbol(),
          name,
          (flags & ClassFile.ACC_STATIC) != 0,
          (flags & ClassFile.ACC_SYNCHRONIZED) != 0,
          name.equals("<init>") || name.equals("<clinit>"));
    }
  }

  private final Shape shape;
  private final Context context;
  private final Fresh fresh = new Fresh();
  private @Nullable Label start;

  Body(Shape shape, Context context) {
    this.shape = shape;
    this.context = context;
  }

  @Override
  public void atStart(CodeBuilder builder) {
    if (shape.synchronizedMethod()) {
      loadMonitor(builder);
      builder.dup();
      builder.invokestatic(Calls.POINTS, "monitorEnter", ON);
      builder.monitorenter();
      start = builder.newBoundLabel();
    }
  }

  @Override
  public void accept(CodeBuilder builder, CodeElement element) {
    element(builder, element, fresh.fills(element));
    if (element instanceof FieldInstruction field && pointed(field)) {
      point(builder, (reads(field) ? "reads " : "writes ") + shown(field));
    } else if (element instanceof MonitorInstruction monitor) {
      monitor(builder, monitor);
    } else if (element instanceof ReturnInstruction && shape.synchronizedMethod()) {
      exit(builder);
    } else if (element instanceof InvokeInstruction call && redirected(builder, call)) {
      return;
    }
    builder.with(element);
  }

  /**
   * A call sent to proptastic in the code's place, whether it is; else a point before it if it's
   * concurrent, and a note before it if it does what no point can be put inside.
   */
  private boolean redirected(CodeBuilder builder, InvokeInstruction call) {
    var redirect = Calls.redirect(call);
    if (redirect.isPresent()) {
      builder.invokestatic(Calls.POINTS, redirect.get().name(), redirect.get().type());
      return true;
    }
    if (Calls.concurrent(call)) {
      point(
          builder,
          "calls " + simple(call.owner().asInternalName()) + "." + call.name().stringValue());
    }
    Calls.unswitched(call).ifPresent(what -> unswitched(builder, what));
    return false;
  }

  /**
   * A point before an array element's read or write, if {@code element} is one, but in a
   * constructor and where it {@code fills} an array just made.
   */
  private void element(CodeBuilder builder, CodeElement element, boolean fills) {
    if (shape.constructor() || fills) {
      return;
    }
    if (element instanceof ArrayLoadInstruction load) {
      point(builder, "reads an element of " + array(load.typeKind()));
    } else if (element instanceof ArrayStoreInstruction store) {
      point(builder, "writes an element of " + array(store.typeKind()));
    }
  }

  /**
   * An array named by what it holds, {@code int[]}: a {@code byte[]} and a {@code boolean[]} share
   * their instructions, and an array of objects is one whatever its class.
   */
  private static String array(TypeKind kind) {
    if (kind == TypeKind.REFERENCE) {
      return "an array of objects";
    }
    var named = kind.name().toLowerCase(Locale.ROOT) + "[]";
    return kind == TypeKind.BYTE ? named + " or boolean[]" : named;
  }

  @Override
  public void atEnd(CodeBuilder builder) {
    if (shape.synchronizedMethod() && start != null) {
      Label end = builder.newBoundLabel();
      Label handler = builder.newBoundLabel();
      exit(builder);
      builder.athrow();
      builder.exceptionCatchAll(start, end, handler);
    }
  }

  private boolean pointed(FieldInstruction field) {
    var owner = field.owner().asInternalName();
    boolean ownFinal =
        owner.equals(shape.owner().descriptorString().substring(1).replace(";", ""))
            && context.finals().contains(field.name().stringValue());
    return !shape.constructor() && context.scope().holds(owner) && !ownFinal;
  }

  private static boolean reads(FieldInstruction field) {
    return field.opcode() == Opcode.GETFIELD || field.opcode() == Opcode.GETSTATIC;
  }

  private static String shown(FieldInstruction field) {
    return simple(field.owner().asInternalName()) + "." + field.name().stringValue();
  }

  /** A monitor entered or left: proptastic is told first, with the method's owner to name it by. */
  private void monitor(CodeBuilder builder, MonitorInstruction monitor) {
    builder.dup();
    if (monitor.opcode() == Opcode.MONITORENTER) {
      loadOwner(builder);
      builder.invokestatic(Calls.POINTS, "monitorEnter", ON_OWNED);
    } else {
      builder.invokestatic(Calls.POINTS, "monitorExit", ON);
    }
  }

  private void exit(CodeBuilder builder) {
    loadMonitor(builder);
    builder.dup();
    builder.invokestatic(Calls.POINTS, "monitorExit", ON);
    builder.monitorexit();
  }

  /** A synchronized method's monitor: its class when static, else this. */
  private void loadMonitor(CodeBuilder builder) {
    if (shape.isStatic()) {
      builder.ldc(shape.owner());
    } else {
      builder.aload(0);
    }
  }

  /** What holds the monitor's field: this, or the class in static code and constructors. */
  private void loadOwner(CodeBuilder builder) {
    if (shape.isStatic() || shape.constructor()) {
      builder.ldc(shape.owner());
    } else {
      builder.aload(0);
    }
  }

  /** Before a call no point can be put inside: {@code Minted.mint defines a hidden class}. */
  private void unswitched(CodeBuilder builder, String what) {
    builder.ldc(simple(shape.owner().displayName()) + "." + shape.method() + " " + what);
    builder.invokestatic(Calls.POINTS, "unswitched", WHERE);
  }

  private static void point(CodeBuilder builder, String where) {
    builder.ldc(where);
    builder.invokestatic(Calls.POINTS, "point", WHERE);
  }

  private static String simple(String internal) {
    return internal.substring(internal.lastIndexOf('/') + 1).replace('$', '.');
  }
}
