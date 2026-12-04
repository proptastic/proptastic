package io.proptastic;

import io.proptastic.core.Choices;
import io.proptastic.core.TypedChoices;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

/** What the fuzzing page's searches read that the library keeps to itself. */
public final class SearchAccess {
  private static final VarHandle PREVIOUS;

  static {
    try {
      PREVIOUS =
          MethodHandles.privateLookupIn(Probes.class, MethodHandles.lookup())
              .findStaticVarHandle(Probes.class, "previous", int.class);
    } catch (ReflectiveOperationException e) {
      throw new ExceptionInInitializerError(e);
    }
  }

  private SearchAccess() {}

  /** The value {@code domain} draws from {@code choices}: a kept input, as the property saw it. */
  public static <T> T drawn(Domain<T> domain, TypedChoices choices) {
    return domain.drawFrom(new Source(Choices.replay(choices)));
  }

  /**
   * Starts the next input's edges afresh, as a search does before each input, but keeps the counts:
   * so random tries' edges add up as a search's do, with no edge from one try's end to the next's
   * start.
   */
  public static void nextInput() {
    PREVIOUS.set(0);
  }
}
