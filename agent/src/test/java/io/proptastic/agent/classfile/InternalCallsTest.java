package io.proptastic.agent.classfile;

import static org.assertj.core.api.Assertions.assertThat;

import io.proptastic.Internal;
import io.proptastic.agent.Scope;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.constantpool.ClassEntry;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * What rewritten code calls in proptastic is marked {@link Internal}: public only so the code the
 * agent rewrote can reach it, and free to change in any release with the agent that calls it.
 */
class InternalCallsTest {
  /** The kit's classes, rewritten for switch points and coverage: every call the rewriter adds. */
  private static final List<String> KIT =
      List.of(
          "io/proptastic/races/Counter",
          "io/proptastic/races/SyncAccount",
          "io/proptastic/races/Transfers",
          "io/proptastic/races/Belt",
          "io/proptastic/races/Mailbox",
          "io/proptastic/races/ParkingMutex",
          "io/proptastic/races/StampedBooks",
          "io/proptastic/races/HandleCounter",
          "io/proptastic/races/Minted",
          "io/proptastic/branches/Branchy",
          "io/proptastic/branches/Header");

  @Test
  void everyClassOfProptasticsThatRewrittenCodeCallsIsInternal() throws ClassNotFoundException {
    var scope = Scope.of("io/proptastic/races/,io/proptastic/branches/;points,coverage");
    var called = new TreeSet<String>();
    for (var name : KIT) {
      called.addAll(proptasticsClasses(new ClassFileRewriter().rewrite(bytes(name), scope, null)));
    }
    assertThat(called)
        .as("proptastic's classes the rewritten kit calls")
        .contains("io.proptastic.Points", "io.proptastic.Probes", "io.proptastic.Compares");
    for (var name : called) {
      var type = Class.forName(name, false, InternalCallsTest.class.getClassLoader());
      assertThat(type.isAnnotationPresent(Internal.class)).as(name).isTrue();
    }
  }

  /** The classes of io.proptastic itself, not the kit's, that {@code bytes} names. */
  private static Set<String> proptasticsClasses(byte[] bytes) {
    var names = new TreeSet<String>();
    for (var entry : ClassFile.of().parse(bytes).constantPool()) {
      if (entry instanceof ClassEntry type) {
        var name = type.asInternalName();
        if (name.startsWith("io/proptastic/") && name.indexOf('/', "io/proptastic/".length()) < 0) {
          names.add(name.replace('/', '.'));
        }
      }
    }
    return names;
  }

  private static byte[] bytes(String name) {
    try (var in = InternalCallsTest.class.getClassLoader().getResourceAsStream(name + ".class")) {
      assertThat(in).as(name).isNotNull();
      return in.readAllBytes();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
