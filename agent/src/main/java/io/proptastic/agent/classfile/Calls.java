package io.proptastic.agent.classfile;

import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.util.Map;
import java.util.Optional;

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
   * Whether {@code call} goes into {@code java.util.concurrent}, bar its locks and constructors.
   */
  static boolean concurrent(InvokeInstruction call) {
    var owner = call.owner().asInternalName();
    return owner.startsWith("java/util/concurrent/")
        && !owner.startsWith("java/util/concurrent/locks/")
        && !call.name().stringValue().equals("<init>");
  }
}
