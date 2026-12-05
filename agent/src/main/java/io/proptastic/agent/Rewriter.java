package io.proptastic.agent;

import org.jspecify.annotations.Nullable;

/**
 * Rewrites a class so its code calls {@code io.proptastic.Points} at each switch point: before each
 * read and write of a field of the scope's classes, at each monitor and lock, around {@code wait}
 * and {@code notify}, and before each call into {@code java.util.concurrent}. The agent picks the
 * first implementation, by the service loader, that runs on the JDK it's in (decision 65): the
 * JDK's own ClassFile API for 24 and later ships first, and one for older JDKs could be its own
 * jar, calling the same {@code Points}, passing the same test kit.
 */
public interface Rewriter {
  /** Whether it can rewrite classes on {@code jdk}. */
  boolean runsOn(Runtime.Version jdk);

  /**
   * {@code bytes}, a class in {@code scope} that {@code loader} is defining (null for the bootstrap
   * loader), with its switch points; null leaves it as it was. It loads no class while it works, as
   * a class loaded from inside the loading of another can load that one a second time: what it
   * needs to know of a class it reads from the class's file, through {@code loader}.
   */
  byte @Nullable [] rewrite(byte[] bytes, Scope scope, @Nullable ClassLoader loader);
}
