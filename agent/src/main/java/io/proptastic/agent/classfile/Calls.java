package io.proptastic.agent.classfile;

import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.lang.invoke.VarHandle;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The calls the rewriter sends to {@code io.proptastic.Points} in place of the code's own: a lock's
 * and a condition's methods, and a monitor's {@code wait} and {@code notify}, each taking the
 * receiver first, so the stack is as the call left it.
 */
final class Calls {
  private Calls() {}

  static final ClassDesc POINTS = ClassDesc.of("io.proptastic.Points");

  static final ClassDesc PROBES = ClassDesc.of("io.proptastic.Probes");

  private static final ClassDesc LOCK = ClassDesc.of("java.util.concurrent.locks.Lock");
  private static final ClassDesc CONDITION = ClassDesc.of("java.util.concurrent.locks.Condition");
  private static final ClassDesc TIME_UNIT = ClassDesc.of("java.util.concurrent.TimeUnit");
  private static final ClassDesc VOID = ConstantDescs.CD_void;
  private static final ClassDesc OBJECT = ConstantDescs.CD_Object;

  /** A lock's and a condition's methods, by name and descriptor: the Points method in its place. */
  private static final Map<String, Redirect> LOCKS =
      Map.ofEntries(
          entry("lock()V", "lock", MethodTypeDesc.of(VOID, LOCK)),
          entry("lockInterruptibly()V", "lockInterruptibly", MethodTypeDesc.of(VOID, LOCK)),
          entry("unlock()V", "unlock", MethodTypeDesc.of(VOID, LOCK)),
          entry("tryLock()Z", "tryLock", MethodTypeDesc.of(ConstantDescs.CD_boolean, LOCK)),
          entry(
              "tryLock(JLjava/util/concurrent/TimeUnit;)Z",
              "tryLock",
              MethodTypeDesc.of(ConstantDescs.CD_boolean, LOCK, ConstantDescs.CD_long, TIME_UNIT)),
          entry(
              "newCondition()Ljava/util/concurrent/locks/Condition;",
              "newCondition",
              MethodTypeDesc.of(CONDITION, LOCK)),
          entry("await()V", "await", MethodTypeDesc.of(VOID, CONDITION)),
          entry(
              "awaitUninterruptibly()V",
              "awaitUninterruptibly",
              MethodTypeDesc.of(VOID, CONDITION)),
          entry("signal()V", "signal", MethodTypeDesc.of(VOID, CONDITION)),
          entry("signalAll()V", "signalAll", MethodTypeDesc.of(VOID, CONDITION)));

  /** A monitor's methods, final in {@code Object}, so whatever class the call names. */
  private static final Map<String, Redirect> MONITORS =
      Map.ofEntries(
          entry("wait()V", "waitOn", MethodTypeDesc.of(VOID, OBJECT)),
          entry("wait(J)V", "waitOn", MethodTypeDesc.of(VOID, OBJECT, ConstantDescs.CD_long)),
          entry(
              "wait(JI)V",
              "waitOn",
              MethodTypeDesc.of(VOID, OBJECT, ConstantDescs.CD_long, ConstantDescs.CD_int)),
          entry("notify()V", "notifyOn", MethodTypeDesc.of(VOID, OBJECT)),
          entry("notifyAll()V", "notifyAllOn", MethodTypeDesc.of(VOID, OBJECT)));

  /**
   * A VarHandle's access modes, by method name: each reads or writes a variable, the JDK's code
   * doing it where the rewriter can't put a point, so the point goes before the call.
   */
  private static final Set<String> ACCESS_MODES =
      Arrays.stream(VarHandle.AccessMode.values())
          .map(VarHandle.AccessMode::methodName)
          .collect(Collectors.toUnmodifiableSet());

  /** A VarHandle's fences, static: an order around the accesses each side of it. */
  private static final Set<String> FENCES =
      Set.of("fullFence", "acquireFence", "releaseFence", "loadLoadFence", "storeStoreFence");

  /** The lookup's calls that make a field handle, whose reads and writes the JDK makes. */
  private static final Set<String> FIELD_HANDLES =
      Set.of(
          "findGetter",
          "findSetter",
          "findStaticGetter",
          "findStaticSetter",
          "unreflectGetter",
          "unreflectSetter");

  /** A reflected field's reads and writes. */
  private static final Set<String> REFLECTED =
      Set.of(
          "get",
          "getBoolean",
          "getByte",
          "getChar",
          "getShort",
          "getInt",
          "getLong",
          "getFloat",
          "getDouble",
          "set",
          "setBoolean",
          "setByte",
          "setChar",
          "setShort",
          "setInt",
          "setLong",
          "setFloat",
          "setDouble");

  /** A Points method: its name and type. */
  record Redirect(String name, MethodTypeDesc type) {}

  private static Map.Entry<String, Redirect> entry(String call, String name, MethodTypeDesc type) {
    return Map.entry(call, new Redirect(name, type));
  }

  /** The Points method that replaces {@code call}, if one does. */
  static Optional<Redirect> redirect(InvokeInstruction call) {
    var key = call.name().stringValue() + call.type().stringValue();
    if (call.owner().asInternalName().startsWith("java/util/concurrent/locks/")) {
      return Optional.ofNullable(LOCKS.get(key));
    }
    return Optional.ofNullable(MONITORS.get(key));
  }

  /**
   * Whether a point goes before {@code call}: a call into {@code java.util.concurrent} bar its
   * constructors, a lock's that isn't sent to proptastic among them, such as a {@code
   * StampedLock}'s or {@code LockSupport}'s; and a VarHandle's access or fence.
   */
  static boolean concurrent(InvokeInstruction call) {
    var owner = call.owner().asInternalName();
    var name = call.name().stringValue();
    if (owner.equals("java/lang/invoke/VarHandle")) {
      return ACCESS_MODES.contains(name) || FENCES.contains(name);
    }
    return owner.startsWith("java/util/concurrent/") && !name.equals("<init>");
  }

  /**
   * What {@code call} does that no point can be put inside, if it does: it defines a hidden class,
   * makes a field handle, or reads or writes a field by reflection. Said with the pass, as a race
   * there can be missed.
   */
  static Optional<String> unswitched(InvokeInstruction call) {
    var owner = call.owner().asInternalName();
    var name = call.name().stringValue();
    if (owner.equals("java/lang/invoke/MethodHandles$Lookup")) {
      if (name.startsWith("defineHiddenClass")) {
        return Optional.of("defines a hidden class, which the agent can't rewrite");
      }
      if (FIELD_HANDLES.contains(name)) {
        return Optional.of(
            "makes a field handle, Lookup." + name + ", whose reads and writes have no point");
      }
    }
    if (owner.equals("java/lang/reflect/Field") && REFLECTED.contains(name)) {
      return Optional.of(
          "reads or writes a field by reflection, Field." + name + ", with no point");
    }
    return Optional.empty();
  }
}
