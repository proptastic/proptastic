package io.proptastic.core;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Serializable;
import java.lang.invoke.MethodType;
import java.lang.invoke.SerializedLambda;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The names a check's lambda gives its inputs, {@code xs} in {@code xs -> …}, so a failure can say
 * {@code xs = [0, 0]}.
 *
 * <p>javac keeps no parameter names for a lambda, even with {@code -parameters}. It does keep them
 * in the class file's local variable table when it compiles with debug information, which Gradle
 * and Maven do by default. So the names come from there: the check's interfaces are {@link
 * Serializable}, which makes javac say which method holds the lambda's body, and that method's last
 * parameters are the lambda's own (captured values come first).
 *
 * <p>A Groovy closure, as a Spock feature passes, reaches proptastic as a proxy around it: its body
 * is the closure's {@code doCall}, whose names come from its parameters or the same table, which
 * groovyc writes too.
 */
public final class Names {
  private Names() {}

  /** The last {@code arity} parameter names of {@code check}'s body, if javac kept them. */
  public static Optional<List<String>> of(Serializable check, int arity) {
    var closure = closure(check, arity);
    if (closure.isPresent()) {
      return closure;
    }
    try {
      var replace = check.getClass().getDeclaredMethod("writeReplace");
      replace.setAccessible(true);
      if (!(replace.invoke(check) instanceof SerializedLambda lambda)) {
        return Optional.empty();
      }
      var loader = check.getClass().getClassLoader();
      var owner = Class.forName(lambda.getImplClass().replace('/', '.'), false, loader);
      var body = body(owner, lambda);
      if (body.isEmpty() || body.get().getParameterCount() < arity) {
        return Optional.empty();
      }
      var named = named(body.get(), arity);
      return named.isPresent() ? named : fromTable(owner, body.get(), arity);
    } catch (ReflectiveOperationException | RuntimeException | IOException e) {
      return Optional.empty();
    }
  }

  /**
   * The names of a Groovy closure's {@code doCall}, when {@code check} is a proxy around one:
   * Groovy converts a closure to an interface through a proxy whose handler holds the closure.
   */
  private static Optional<List<String>> closure(Object check, int arity) {
    if (!java.lang.reflect.Proxy.isProxyClass(check.getClass())) {
      return Optional.empty();
    }
    try {
      var handler = java.lang.reflect.Proxy.getInvocationHandler(check);
      var delegate = handler.getClass().getMethod("getDelegate").invoke(handler);
      if (delegate == null) {
        return Optional.empty();
      }
      var owner = delegate.getClass();
      for (var method : owner.getDeclaredMethods()) {
        if (method.getName().equals("doCall") && method.getParameterCount() == arity) {
          var named = named(method, arity);
          return named.isPresent() ? named : fromTable(owner, method, arity);
        }
      }
      return Optional.empty();
    } catch (ReflectiveOperationException | RuntimeException | IOException e) {
      return Optional.empty();
    }
  }

  /** The method javac compiled the lambda's body into. */
  private static Optional<Method> body(Class<?> owner, SerializedLambda lambda) {
    Method body = null;
    for (var method : owner.getDeclaredMethods()) {
      if (method.getName().equals(lambda.getImplMethodName())
          && descriptor(method).equals(lambda.getImplMethodSignature())) {
        body = method;
      }
    }
    return Optional.ofNullable(body);
  }

  /** The last {@code arity} names, if the method's parameters kept them ({@code -parameters}). */
  private static Optional<List<String>> named(Method body, int arity) {
    var parameters = body.getParameters();
    var names = new ArrayList<String>();
    for (int i = parameters.length - arity; i < parameters.length; i++) {
      if (!parameters[i].isNamePresent()) {
        return Optional.empty();
      }
      names.add(parameters[i].getName());
    }
    return Optional.of(names);
  }

  private static String descriptor(Method method) {
    return MethodType.methodType(method.getReturnType(), method.getParameterTypes())
        .toMethodDescriptorString();
  }

  /** The names from the class file's local variable table, slot by slot. */
  private static Optional<List<String>> fromTable(Class<?> owner, Method body, int arity)
      throws IOException {
    var resource = owner.getName().replace('.', '/') + ".class";
    var loader = owner.getClassLoader();
    try (InputStream in =
        loader == null
            ? ClassLoader.getSystemResourceAsStream(resource)
            : loader.getResourceAsStream(resource)) {
      if (in == null) {
        return Optional.empty();
      }
      return lastNames(
          table(new DataInputStream(in), body.getName(), descriptor(body)), body, arity);
    }
  }

  /** The names in the slots of the method's last {@code arity} parameters. */
  private static Optional<List<String>> lastNames(
      Map<Integer, String> slots, Method body, int arity) {
    int slot = Modifier.isStatic(body.getModifiers()) ? 0 : 1;
    var types = body.getParameterTypes();
    var names = new ArrayList<String>();
    for (int i = 0; i < types.length; i++) {
      if (i >= types.length - arity) {
        var name = slots.get(slot);
        if (name == null) {
          return Optional.empty();
        }
        names.add(name);
      }
      slot += types[i] == long.class || types[i] == double.class ? 2 : 1;
    }
    return Optional.of(names);
  }

  /** A method's local variable names live from its first instruction, by slot. */
  private static Map<Integer, String> table(DataInputStream in, String name, String descriptor)
      throws IOException {
    in.readInt(); // magic
    in.readUnsignedShort();
    in.readUnsignedShort();
    var utf8 = constants(in);
    in.readUnsignedShort(); // access
    in.readUnsignedShort(); // this
    in.readUnsignedShort(); // super
    in.skipNBytes(2L * in.readUnsignedShort()); // interfaces
    skipMembers(in, in.readUnsignedShort()); // fields
    int methods = in.readUnsignedShort();
    for (int m = 0; m < methods; m++) {
      in.readUnsignedShort();
      // Both read, whatever the name: the descriptor's index comes next in the stream.
      var methodName = utf8[in.readUnsignedShort()];
      var methodDescriptor = utf8[in.readUnsignedShort()];
      boolean wanted = name.equals(methodName) && descriptor.equals(methodDescriptor);
      var slots = attributes(in, utf8, wanted);
      if (wanted) {
        return slots;
      }
    }
    return Map.of();
  }

  /** The constant pool's strings, by index; every other constant is skipped. */
  private static String[] constants(DataInputStream in) throws IOException {
    int count = in.readUnsignedShort();
    var utf8 = new String[count];
    for (int i = 1; i < count; i++) {
      int tag = in.readUnsignedByte();
      switch (tag) {
        case 1 -> utf8[i] = in.readUTF();
        case 3, 4 -> in.readInt();
        case 5, 6 -> {
          in.readLong();
          i++; // a long or double takes two entries
        }
        case 7, 8, 16, 19, 20 -> in.readUnsignedShort();
        case 9, 10, 11, 12, 17, 18 -> in.readInt();
        case 15 -> {
          in.readUnsignedByte();
          in.readUnsignedShort();
        }
        default -> throw new IOException("unknown constant tag " + tag);
      }
    }
    return utf8;
  }

  /**
   * A method's attributes, read past; its Code's local variables if it's the one {@code wanted}.
   */
  private static Map<Integer, String> attributes(DataInputStream in, String[] utf8, boolean wanted)
      throws IOException {
    int attributes = in.readUnsignedShort();
    for (int a = 0; a < attributes; a++) {
      var attribute = utf8[in.readUnsignedShort()];
      long length = Integer.toUnsignedLong(in.readInt());
      if (!wanted || !"Code".equals(attribute)) {
        in.skipNBytes(length);
        continue;
      }
      in.readUnsignedShort(); // max stack
      in.readUnsignedShort(); // max locals
      in.skipNBytes(Integer.toUnsignedLong(in.readInt())); // code
      in.skipNBytes(8L * in.readUnsignedShort()); // exception table
      return codeSlots(in, utf8);
    }
    return Map.of();
  }

  /** The Code attribute's own attributes, from which its local variable table's names. */
  private static Map<Integer, String> codeSlots(DataInputStream in, String[] utf8)
      throws IOException {
    int inner = in.readUnsignedShort();
    var slots = new HashMap<Integer, String>();
    for (int i = 0; i < inner; i++) {
      var innerName = utf8[in.readUnsignedShort()];
      long innerLength = Integer.toUnsignedLong(in.readInt());
      if (!"LocalVariableTable".equals(innerName)) {
        in.skipNBytes(innerLength);
        continue;
      }
      int entries = in.readUnsignedShort();
      for (int e = 0; e < entries; e++) {
        int start = in.readUnsignedShort();
        in.readUnsignedShort(); // length
        var local = utf8[in.readUnsignedShort()];
        in.readUnsignedShort(); // descriptor
        int index = in.readUnsignedShort();
        if (start == 0) {
          slots.put(index, local);
        }
      }
    }
    return slots;
  }

  private static void skipMembers(DataInputStream in, int count) throws IOException {
    for (int i = 0; i < count; i++) {
      in.skipNBytes(6);
      int attributes = in.readUnsignedShort();
      for (int a = 0; a < attributes; a++) {
        in.readUnsignedShort();
        in.skipNBytes(Integer.toUnsignedLong(in.readInt()));
      }
    }
  }
}
