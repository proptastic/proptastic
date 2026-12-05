package io.proptastic.races;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.invoke.MethodHandles;

/**
 * 8. Code that defines a hidden class as it runs, from its own {@code Shape}'s bytes: the hidden
 * copy is never offered to the agent, so has no points, and the pass says so.
 */
public final class Minted {
  private int minted;

  public synchronized void mint() {
    try (var in = Minted.class.getResourceAsStream("Minted$Shape.class")) {
      if (in == null) {
        throw new IllegalStateException("no Minted$Shape.class beside Minted");
      }
      MethodHandles.lookup().defineHiddenClass(in.readAllBytes(), false);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (IllegalAccessException e) {
      throw new IllegalStateException(e);
    }
    minted = minted + 1;
  }

  @Override
  public synchronized String toString() {
    return "minted " + minted;
  }

  /** What the hidden class is made from. */
  static final class Shape {
    private Shape() {}
  }
}
