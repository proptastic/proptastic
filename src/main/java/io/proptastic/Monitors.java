package io.proptastic;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.concurrent.locks.Lock;

/**
 * How a lock or monitor the agent's code meets is named for a reader: by the field that holds it,
 * {@code monitor of Transfers.london}, where it can be found, else by its class, {@code monitor of
 * SyncAccount}, numbered by the schedule in the order it meets them.
 */
final class Monitors {
  private Monitors() {}

  /**
   * {@code monitor}'s kind, as the field of {@code owner}'s that holds it names it, if one does.
   */
  // a monitor is the object itself, not whatever equals it
  @SuppressWarnings("ReferenceEquality")
  static String kind(Object monitor, Object owner) {
    if (monitor == owner) {
      return byClass(monitor);
    }
    var type = owner instanceof Class<?> named ? named : owner.getClass();
    for (var each = type; each != null && each != Object.class; each = each.getSuperclass()) {
      for (var field : each.getDeclaredFields()) {
        if (holds(field, owner, monitor)) {
          return "monitor of " + each.getSimpleName() + "." + field.getName();
        }
      }
    }
    return byClass(monitor);
  }

  /** {@code monitor of SyncAccount}, or a lock's own class's name, {@code ReentrantLock}. */
  static String byClass(Object held) {
    var type = held instanceof Class<?> named ? named : held.getClass();
    return (held instanceof Lock ? "" : "monitor of ") + type.getSimpleName();
  }

  // a monitor is the object itself, not whatever equals it
  @SuppressWarnings("ReferenceEquality")
  private static boolean holds(Field field, Object owner, Object monitor) {
    boolean isStatic = Modifier.isStatic(field.getModifiers());
    if (field.getType().isPrimitive() || (owner instanceof Class<?> && !isStatic)) {
      return false;
    }
    try {
      return field.trySetAccessible() && field.get(isStatic ? null : owner) == monitor;
    } catch (IllegalAccessException e) {
      return false;
    }
  }
}
