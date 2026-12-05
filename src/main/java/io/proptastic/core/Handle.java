package io.proptastic.core;

/**
 * A value an earlier step kept, as a step's argument names it: the {@code number}th its {@code
 * Handles} named {@code name} kept in the run, from 1. A failure prints it {@code account1}, after
 * the step that made it, {@code var account1 = open("alice")}, and pins it {@code handle("account",
 * 1)}, so a replay passes the step whatever that run's first account is.
 *
 * @param name the name its handles were given, {@code handles("account")}
 * @param number which of them, in the order the run kept them, from 1
 */
public record Handle(String name, int number) {
  /** {@code account1}: the handle as a step's argument reads. */
  @Override
  public String toString() {
    return name + number;
  }
}
