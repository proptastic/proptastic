package io.proptastic;

import io.proptastic.core.Plain;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * A sealed type's permitted subtypes in a fixed order: the order its {@code permits} clause names
 * them, as javac writes them to the class file's {@code PermittedSubclasses} attribute, or, where
 * the class file can't be read, by binary name. {@code Class.getPermittedSubclasses()} promises no
 * order, and the first is the simplest, so draws and shrinks can't rest on it; and it leaves out a
 * subtype that can't be loaded without a word, which here is an error that names it.
 */
final class PermittedOrder {
  private PermittedOrder() {}

  /** {@code sealed}'s permitted subtypes, each loaded, in their declared order. */
  static List<Class<?>> of(Class<?> sealed) {
    var names = declared(sealed);
    if (names.isEmpty()) {
      var byName = new ArrayList<>(Arrays.asList(sealed.getPermittedSubclasses()));
      byName.sort(Comparator.comparing(Class::getName));
      return byName;
    }
    var loaded = new ArrayList<Class<?>>();
    for (var name : names.get()) {
      loaded.add(load(sealed, name));
    }
    return loaded;
  }

  static Class<?> load(Class<?> sealed, String name) {
    try {
      return Class.forName(name, false, sealed.getClassLoader());
    } catch (ClassNotFoundException | LinkageError e) {
      throw new IllegalArgumentException(
          Plain.format(
              "%s permits %s, which can't be loaded: %s", sealed.getName(), name, e.getMessage()),
          e);
    }
  }

  /** The binary names the class file's PermittedSubclasses attribute lists, in order. */
  static Optional<List<String>> declared(Class<?> sealed) {
    var file = sealed.getName().substring(sealed.getName().lastIndexOf('.') + 1) + ".class";
    try (InputStream in = sealed.getResourceAsStream(file)) {
      if (in == null) {
        return Optional.empty();
      }
      return ClassFile.permitted(new DataInputStream(in));
    } catch (IOException e) {
      return Optional.empty();
    }
  }
}
