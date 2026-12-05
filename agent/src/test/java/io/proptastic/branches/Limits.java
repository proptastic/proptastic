package io.proptastic.branches;

/**
 * Limits whose bugs only one int reaches, one each side of 0: a search finds them only by trying
 * what the code compared with, as the int it is.
 */
public final class Limits {
  private Limits() {}

  public static void above(int amount) {
    if (amount == 1000) {
      throw new IllegalStateException("an amount of 1000 breaks the limit");
    }
  }

  public static void below(int amount) {
    if (amount == -1000) {
      throw new IllegalStateException("an amount of -1000 breaks the limit");
    }
  }
}
