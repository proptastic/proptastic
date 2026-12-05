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
 * and a condition's methods, a monitor's {@code wait} and {@code notify}, {@code LockSupport}'s
 * parks, a blocking queue's {@code put} and {@code take}, and a {@code StampedLock}'s blocking
 * calls, each taking the receiver first, so the stack is as the call left it.
 */
final class Calls {
  private Calls() {}

  static final ClassDesc POINTS = ClassDesc.of("io.proptastic.Points");

  static final ClassDesc PROBES = ClassDesc.of("io.proptastic.Probes");

  private static final ClassDesc LOCK = ClassDesc.of("java.util.concurrent.locks.Lock");
  private static final ClassDesc CONDITION = ClassDesc.of("java.util.concurrent.locks.Condition");
  private static final ClassDesc TIME_UNIT = ClassDesc.of("java.util.concurrent.TimeUnit");
  private static final ClassDesc QUEUE = ClassDesc.of("java.util.concurrent.BlockingQueue");
  private static final ClassDesc STAMPED = ClassDesc.of("java.util.concurrent.locks.StampedLock");
  private static final ClassDesc LONG = ConstantDescs.CD_long;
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

  /** {@code LockSupport}'s parks and its unpark, static: the same call in {@code Points}. */
  private static final Map<String, Redirect> PARKS =
      Map.ofEntries(
          same("park()V", "park"),
          same("park(Ljava/lang/Object;)V", "park"),
          same("parkNanos(J)V", "parkNanos"),
          same("parkNanos(Ljava/lang/Object;J)V", "parkNanos"),
          same("parkUntil(J)V", "parkUntil"),
          same("parkUntil(Ljava/lang/Object;J)V", "parkUntil"),
          same("unpark(Ljava/lang/Thread;)V", "unpark"));

  /** A blocking queue's calls that wait, for room or for an element, and its monitor's. */
  private static final Map<String, Redirect> QUEUES =
      withMonitors(
          entry("put(Ljava/lang/Object;)V", "put", MethodTypeDesc.of(VOID, QUEUE, OBJECT)),
          entry("take()Ljava/lang/Object;", "take", MethodTypeDesc.of(OBJECT, QUEUE)),
          entry(
              "offer(Ljava/lang/Object;JLjava/util/concurrent/TimeUnit;)Z",
              "offer",
              MethodTypeDesc.of(ConstantDescs.CD_boolean, QUEUE, OBJECT, LONG, TIME_UNIT)),
          entry(
              "poll(JLjava/util/concurrent/TimeUnit;)Ljava/lang/Object;",
              "poll",
              MethodTypeDesc.of(OBJECT, QUEUE, LONG, TIME_UNIT)));

  /** The JDK's blocking queues, by the class a call names: the queue's own, or its interface. */
  private static final Set<String> QUEUE_TYPES =
      Set.of(
          "java/util/concurrent/BlockingQueue",
          "java/util/concurrent/BlockingDeque",
          "java/util/concurrent/TransferQueue",
          "java/util/concurrent/ArrayBlockingQueue",
          "java/util/concurrent/LinkedBlockingQueue",
          "java/util/concurrent/LinkedBlockingDeque",
          "java/util/concurrent/LinkedTransferQueue",
          "java/util/concurrent/PriorityBlockingQueue",
          "java/util/concurrent/DelayQueue",
          "java/util/concurrent/SynchronousQueue");

  /** A {@code StampedLock}'s calls that wait for its write lock or a read lock. */
  private static final Map<String, Redirect> STAMPED_LOCKS =
      Map.ofEntries(
          entry("writeLock()J", "writeLock", MethodTypeDesc.of(LONG, STAMPED)),
          entry("readLock()J", "readLock", MethodTypeDesc.of(LONG, STAMPED)),
          entry(
              "writeLockInterruptibly()J",
              "writeLockInterruptibly",
              MethodTypeDesc.of(LONG, STAMPED)),
          entry(
              "readLockInterruptibly()J",
              "readLockInterruptibly",
              MethodTypeDesc.of(LONG, STAMPED)),
          entry(
              "tryWriteLock(JLjava/util/concurrent/TimeUnit;)J",
              "tryWriteLock",
              MethodTypeDesc.of(LONG, STAMPED, LONG, TIME_UNIT)),
          entry(
              "tryReadLock(JLjava/util/concurrent/TimeUnit;)J",
              "tryReadLock",
              MethodTypeDesc.of(LONG, STAMPED, LONG, TIME_UNIT)));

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

  @SafeVarargs
  private static Map<String, Redirect> withMonitors(Map.Entry<String, Redirect>... entries) {
    var table = new java.util.HashMap<>(MONITORS);
    for (var each : entries) {
      table.put(each.getKey(), each.getValue());
    }
    return Map.copyOf(table);
  }

  /** A static call whose stand-in takes what it takes. */
  private static Map.Entry<String, Redirect> same(String call, String name) {
    var type = MethodTypeDesc.ofDescriptor(call.substring(call.indexOf('(')));
    return entry(call, name, type);
  }

  /** The Points method that replaces {@code call}, if one does. */
  static Optional<Redirect> redirect(InvokeInstruction call) {
    var key = call.name().stringValue() + call.type().stringValue();
    return Optional.ofNullable(table(call.owner().asInternalName()).get(key));
  }

  /** The calls sent to proptastic for a call that names {@code owner}. */
  private static Map<String, Redirect> table(String owner) {
    if (owner.equals("java/util/concurrent/locks/LockSupport")) {
      return PARKS;
    }
    if (owner.equals("java/util/concurrent/locks/StampedLock")) {
      return STAMPED_LOCKS;
    }
    if (owner.startsWith("java/util/concurrent/locks/")) {
      return LOCKS;
    }
    return QUEUE_TYPES.contains(owner) ? QUEUES : MONITORS;
  }

  /**
   * Whether a point goes before {@code call}: a call into {@code java.util.concurrent} bar its
   * constructors, a lock's that isn't sent to proptastic among them, such as a {@code
   * StampedLock}'s {@code unlockWrite}; and a VarHandle's access or fence.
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
