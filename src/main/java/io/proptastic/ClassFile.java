package io.proptastic;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Just enough of a class file (JVMS chapter 4) to read its {@code PermittedSubclasses} attribute:
 * the constant pool, skipped past fields and methods, then the class's own attributes.
 */
final class ClassFile {
  private ClassFile() {}

  private static final int MAGIC = 0xCAFEBABE;

  /** The binary names the attribute lists, in order; empty when the file has none. */
  static Optional<List<String>> permitted(DataInputStream in) throws IOException {
    if (in.readInt() != MAGIC) {
      return Optional.empty();
    }
    in.readUnsignedShort(); // minor version
    in.readUnsignedShort(); // major version
    var pool = Pool.read(in);
    in.readUnsignedShort(); // access flags
    in.readUnsignedShort(); // this class
    in.readUnsignedShort(); // super class
    skip(in, in.readUnsignedShort() * 2L); // interfaces
    skipMembers(in); // fields
    skipMembers(in); // methods
    int attributes = in.readUnsignedShort();
    for (int i = 0; i < attributes; i++) {
      var name = pool.utf8(in.readUnsignedShort());
      long length = Integer.toUnsignedLong(in.readInt());
      if (name.equals("PermittedSubclasses")) {
        return Optional.of(classes(in, pool));
      }
      skip(in, length);
    }
    return Optional.empty();
  }

  private static List<String> classes(DataInputStream in, Pool pool) throws IOException {
    int count = in.readUnsignedShort();
    var names = new ArrayList<String>(count);
    for (int i = 0; i < count; i++) {
      names.add(pool.className(in.readUnsignedShort()));
    }
    return names;
  }

  private static void skipMembers(DataInputStream in) throws IOException {
    int members = in.readUnsignedShort();
    for (int i = 0; i < members; i++) {
      skip(in, 6); // access flags, name, descriptor
      int attributes = in.readUnsignedShort();
      for (int j = 0; j < attributes; j++) {
        in.readUnsignedShort();
        skip(in, Integer.toUnsignedLong(in.readInt()));
      }
    }
  }

  static void skip(DataInputStream in, long count) throws IOException {
    long left = count;
    while (left > 0) {
      int skipped = in.skipBytes((int) Math.min(left, Integer.MAX_VALUE));
      if (skipped <= 0) {
        throw new IOException("the class file ended early");
      }
      left -= skipped;
    }
  }

  /** The constant pool's UTF-8 entries and the class entries pointing at them. */
  private static final class Pool {
    private final String[] utf8;
    private final int[] classNames;

    private Pool(int size) {
      utf8 = new String[size];
      classNames = new int[size];
    }

    static Pool read(DataInputStream in) throws IOException {
      int count = in.readUnsignedShort();
      var pool = new Pool(count);
      for (int at = 1; at < count; at++) {
        at += pool.entry(in, at);
      }
      return pool;
    }

    /** Reads the entry at {@code at}; 1 when it takes two slots, as a long or a double does. */
    private int entry(DataInputStream in, int at) throws IOException {
      int tag = in.readUnsignedByte();
      switch (tag) {
        case 1 -> utf8[at] = in.readUTF();
        case 7 -> classNames[at] = in.readUnsignedShort();
        case 3, 4, 9, 10, 11, 12, 17, 18 -> skip(in, 4);
        case 5, 6 -> {
          skip(in, 8);
          return 1;
        }
        case 8, 16, 19, 20 -> skip(in, 2);
        case 15 -> skip(in, 3);
        default -> throw new IOException("constant pool tag " + tag + " isn't one JVMS 4.4 has");
      }
      return 0;
    }

    String utf8(int index) {
      var text = utf8[index];
      return text == null ? "" : text;
    }

    /**
     * A class entry's binary name: {@code com/example/Shape$Circle} as {@code
     * com.example.Shape$Circle}.
     */
    String className(int index) {
      return utf8(classNames[index]).replace('/', '.');
    }
  }
}
