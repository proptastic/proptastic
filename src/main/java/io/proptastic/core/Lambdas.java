package io.proptastic.core;

import io.proptastic.Internal;
import java.io.Serializable;
import java.lang.invoke.SerializedLambda;
import java.util.Optional;

/** What javac records of a serializable lambda or method reference: its class and its method. */
@Internal
public final class Lambdas {
  private Lambdas() {}

  /** {@code lambda}'s serialized form, if it is a lambda or a method reference javac made. */
  public static Optional<SerializedLambda> serialized(Serializable lambda) {
    try {
      var replace = lambda.getClass().getDeclaredMethod("writeReplace");
      replace.setAccessible(true);
      return replace.invoke(lambda) instanceof SerializedLambda serialized
          ? Optional.of(serialized)
          : Optional.empty();
    } catch (ReflectiveOperationException | RuntimeException e) {
      return Optional.empty();
    }
  }

  /** The class that holds {@code lambda}'s body, loaded as {@code by}'s loader loads it. */
  public static Class<?> owner(SerializedLambda lambda, Class<?> by) throws ClassNotFoundException {
    return Class.forName(lambda.getImplClass().replace('/', '.'), false, by.getClassLoader());
  }
}
