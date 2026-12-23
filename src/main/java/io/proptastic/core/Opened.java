package io.proptastic.core;

import io.proptastic.Internal;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.InaccessibleObjectException;

/// Reaches into a test's own types, which a test that's a module has to allow.
@Internal
public final class Opened {
  private Opened() {}

  /// Makes `member` callable, or says what to add to the module of `type`, which it belongs to.
  public static void open(AccessibleObject member, Class<?> type) {
    try {
      member.setAccessible(true);
    } catch (InaccessibleObjectException e) {
      throw new IllegalArgumentException(refused(type, Opened.class.getModule()), e);
    }
  }

  static String refused(Class<?> type, Module to) {
    var opens = "opens " + type.getPackageName() + (to.isNamed() ? " to " + to.getName() : "");
    return Plain.format(
        "proptastic can't reach into %s: its module, %s, doesn't open its package."
            + " Add `%s;` to its module-info.java",
        type.getSimpleName(), type.getModule().getName(), opens);
  }
}
