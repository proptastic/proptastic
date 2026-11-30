package io.proptastic.core;

/** A test as Kotest runs one: the body of a lambda, {@code invokeSuspend} in a nested class. */
final class KotestLikeSpec {
  static Caller test() {
    return new Lambda().invokeSuspend(new Object());
  }

  /** A Kotlin lambda's class, as {@code SortSpec$1$1} is. */
  static final class Lambda {
    Caller invokeSuspend(Object result) {
      return Caller.find();
    }
  }
}
