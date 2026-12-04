package io.proptastic.agent.classfile;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.classfile.Opcode;
import java.lang.classfile.constantpool.ConstantPoolBuilder;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import org.junit.jupiter.api.Test;

/**
 * Which calls get a point before them, which are sent to proptastic, and which are noted as places
 * no point can be put inside (decision 65).
 */
class CallsTest {
  private static InvokeInstruction call(String owner, String name, String type) {
    var pool = ConstantPoolBuilder.of();
    return InvokeInstruction.of(
        Opcode.INVOKEVIRTUAL,
        pool.methodRefEntry(
            ClassDesc.ofInternalName(owner), name, MethodTypeDesc.ofDescriptor(type)));
  }

  @Test
  void aVarHandlesAccessesAndFencesArePoints() {
    var handle = "java/lang/invoke/VarHandle";
    assertThat(Calls.concurrent(call(handle, "getVolatile", "(Ljava/lang/Object;)I"))).isTrue();
    assertThat(Calls.concurrent(call(handle, "setRelease", "(Ljava/lang/Object;I)V"))).isTrue();
    assertThat(Calls.concurrent(call(handle, "compareAndSet", "(Ljava/lang/Object;II)Z"))).isTrue();
    assertThat(Calls.concurrent(call(handle, "getAndAdd", "(Ljava/lang/Object;I)I"))).isTrue();
    assertThat(Calls.concurrent(call(handle, "fullFence", "()V"))).isTrue();
    assertThat(Calls.concurrent(call(handle, "releaseFence", "()V"))).isTrue();
    // what a handle is, not what it reaches
    assertThat(Calls.concurrent(call(handle, "varType", "()Ljava/lang/Class;"))).isFalse();
  }

  @Test
  void aStampedLocksAndLockSupportsCallsArePoints() {
    var stamped = "java/util/concurrent/locks/StampedLock";
    assertThat(Calls.redirect(call(stamped, "writeLock", "()J"))).isEmpty();
    assertThat(Calls.concurrent(call(stamped, "writeLock", "()J"))).isTrue();
    assertThat(Calls.concurrent(call(stamped, "validate", "(J)Z"))).isTrue();
    var support = "java/util/concurrent/locks/LockSupport";
    assertThat(Calls.concurrent(call(support, "unpark", "(Ljava/lang/Thread;)V"))).isTrue();
    assertThat(Calls.concurrent(call(support, "park", "()V"))).isTrue();
    assertThat(Calls.concurrent(call(stamped, "<init>", "()V"))).isFalse();
  }

  @Test
  void aLocksOwnCallsAreStillSentToProptastic() {
    var lock = call("java/util/concurrent/locks/ReentrantLock", "lock", "()V");
    assertThat(Calls.redirect(lock)).isPresent();
  }

  @Test
  void callsNoPointCanBePutInsideAreNoted() {
    var lookup = "java/lang/invoke/MethodHandles$Lookup";
    assertThat(
            Calls.unswitched(
                call(
                    lookup,
                    "defineHiddenClass",
                    "([BZ[Ljava/lang/invoke/MethodHandles$Lookup$ClassOption;)"
                        + "Ljava/lang/invoke/MethodHandles$Lookup;")))
        .contains("defines a hidden class, which the agent can't rewrite");
    assertThat(
            Calls.unswitched(
                call(
                    lookup,
                    "findGetter",
                    "(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/Class;)"
                        + "Ljava/lang/invoke/MethodHandle;")))
        .contains("makes a field handle, Lookup.findGetter, whose reads and writes have no point");
    assertThat(
            Calls.unswitched(call("java/lang/reflect/Field", "setInt", "(Ljava/lang/Object;I)V")))
        .contains("reads or writes a field by reflection, Field.setInt, with no point");
    // a handle to a method runs that method, rewritten when its class is in scope
    assertThat(
            Calls.unswitched(
                call("java/lang/invoke/MethodHandle", "invokeExact", "(Ljava/lang/Object;)V")))
        .isEmpty();
    assertThat(Calls.unswitched(call("java/lang/reflect/Field", "getName", "()Ljava/lang/String;")))
        .isEmpty();
  }
}
