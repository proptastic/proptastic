package io.proptastic.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.Serializable;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The names a check gives its inputs, from each way a test's language hands proptastic one. */
class NamesTest {
  /**
   * Stands in for a Groovy closure: its body is {@code doCall}, compiled with debug information.
   */
  static final class Closure {
    Object doCall(Object xs) {
      return xs;
    }
  }

  /** Stands in for Groovy's handler of a closure converted to an interface. */
  static final class ConvertedClosure implements InvocationHandler {
    private final Object closure = new Closure();

    public Object getDelegate() {
      return closure;
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) {
      return null;
    }
  }

  /** A Spock feature's check: a proxy around a closure, named from the closure's {@code doCall}. */
  @Test
  void aClosuresInputsAreNamedFromItsBody() {
    var check =
        (Serializable)
            Proxy.newProxyInstance(
                NamesTest.class.getClassLoader(),
                new Class<?>[] {Serializable.class},
                new ConvertedClosure());
    assertEquals(Optional.of(List.of("xs")), Names.of(check, 1));
    assertEquals(Optional.empty(), Names.of(check, 2));
  }
}
