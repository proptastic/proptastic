package io.proptastic.agent.classfile;

import java.lang.classfile.CodeElement;
import java.lang.classfile.Opcode;
import java.lang.classfile.PseudoInstruction;
import java.lang.classfile.instruction.ArrayStoreInstruction;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.LabelTarget;
import java.lang.classfile.instruction.LoadInstruction;
import java.lang.classfile.instruction.NewMultiArrayInstruction;
import java.lang.classfile.instruction.NewPrimitiveArrayInstruction;
import java.lang.classfile.instruction.NewReferenceArrayInstruction;
import java.lang.classfile.instruction.StackInstruction;

/**
 * Which array stores fill an array the method has only just made: a new array, then {@code dup}, an
 * index and a value, each one instruction that only pushes, then the store, as javac writes an
 * array initializer and a varargs call's array. No other thread can see that array yet, so its
 * stores need no point. Anything else, a jump target among it, and the store is pointed.
 */
final class Fresh {
  /** How far into the pattern the code so far is. */
  private enum Seen {
    NOTHING,
    MADE,
    DUPLICATED,
    INDEXED,
    VALUED
  }

  private Seen seen = Seen.NOTHING;

  /** Moves past {@code element}: whether it's a store into the array just made. */
  boolean fills(CodeElement element) {
    if (element instanceof PseudoInstruction && !(element instanceof LabelTarget)) {
      return false;
    }
    boolean fills = element instanceof ArrayStoreInstruction && seen == Seen.VALUED;
    seen = next(element);
    return fills;
  }

  private Seen next(CodeElement element) {
    if (makesAnArray(element)) {
      return Seen.MADE;
    }
    if (element instanceof StackInstruction stack && stack.opcode() == Opcode.DUP) {
      return seen == Seen.MADE ? Seen.DUPLICATED : Seen.NOTHING;
    }
    if (element instanceof LoadInstruction || element instanceof ConstantInstruction) {
      return pushed();
    }
    if (element instanceof ArrayStoreInstruction && seen == Seen.VALUED) {
      return Seen.MADE;
    }
    return Seen.NOTHING;
  }

  private static boolean makesAnArray(CodeElement element) {
    return element instanceof NewPrimitiveArrayInstruction
        || element instanceof NewReferenceArrayInstruction
        || element instanceof NewMultiArrayInstruction;
  }

  /** After one instruction that only pushes: the index, then the value, else out of the pattern. */
  private Seen pushed() {
    return switch (seen) {
      case DUPLICATED -> Seen.INDEXED;
      case INDEXED -> Seen.VALUED;
      default -> Seen.NOTHING;
    };
  }
}
