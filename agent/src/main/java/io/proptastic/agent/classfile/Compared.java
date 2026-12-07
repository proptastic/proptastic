package io.proptastic.agent.classfile;

import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.Instruction;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.BranchInstruction;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LabelTarget;
import java.lang.classfile.instruction.OperatorInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.util.Map;

/**
 * One method's comparisons, told to fuzz (decision 71): a branch on two ints becomes {@code
 * Compares.icmp(a, b)} and the same branch on its sign, {@code lcmp} becomes {@code Compares.lcmp},
 * and {@code String.equals} becomes {@code Compares.equals}. Each does what the code did, and while
 * a search runs, keeps what it compared with, so the search can try that value: the magic number or
 * string a branch waits for. A comparison whose right side a constant instruction pushed just
 * before it, as javac writes {@code x != 0xCA}, calls {@code icmpConstant} or {@code lcmpConstant},
 * which keep the constant alone.
 */
final class Compared implements CodeTransform {
  private static final ClassDesc COMPARES = ClassDesc.of("io.proptastic.Compares");
  private static final ClassDesc STRING = ConstantDescs.CD_String;

  /** A branch on two ints, to the branch on {@code Integer.compare}'s sign that means the same. */
  private static final Map<Opcode, Opcode> ON_SIGN =
      Map.of(
          Opcode.IF_ICMPEQ, Opcode.IFEQ,
          Opcode.IF_ICMPNE, Opcode.IFNE,
          Opcode.IF_ICMPLT, Opcode.IFLT,
          Opcode.IF_ICMPGE, Opcode.IFGE,
          Opcode.IF_ICMPGT, Opcode.IFGT,
          Opcode.IF_ICMPLE, Opcode.IFLE);

  /** Whether the last instruction pushed a constant, with no place to jump to since. */
  private boolean constant;

  @Override
  public void accept(CodeBuilder builder, CodeElement element) {
    boolean afterConstant = followsConstant(element);
    if (element instanceof BranchInstruction branch && ON_SIGN.containsKey(branch.opcode())) {
      builder.invokestatic(
          COMPARES,
          afterConstant ? "icmpConstant" : "icmp",
          MethodTypeDesc.of(ConstantDescs.CD_int, ConstantDescs.CD_int, ConstantDescs.CD_int));
      builder.branch(ON_SIGN.get(branch.opcode()), branch.target());
    } else if (element instanceof OperatorInstruction operator
        && operator.opcode() == Opcode.LCMP) {
      builder.invokestatic(
          COMPARES,
          afterConstant ? "lcmpConstant" : "lcmp",
          MethodTypeDesc.of(ConstantDescs.CD_int, ConstantDescs.CD_long, ConstantDescs.CD_long));
    } else if (element instanceof InvokeInstruction call && stringEquals(call)) {
      builder.invokestatic(
          COMPARES,
          "equals",
          MethodTypeDesc.of(ConstantDescs.CD_boolean, STRING, ConstantDescs.CD_Object));
    } else {
      builder.with(element);
    }
  }

  /**
   * Whether the instruction before {@code element} pushed a constant, with no place to jump to
   * between them; and notes whether {@code element} is one, for the next.
   */
  private boolean followsConstant(CodeElement element) {
    boolean after = constant;
    if (element instanceof Instruction) {
      constant = element instanceof ConstantInstruction;
    } else if (element instanceof LabelTarget) {
      constant = false;
    }
    return after;
  }

  private static boolean stringEquals(InvokeInstruction call) {
    return call.opcode() == Opcode.INVOKEVIRTUAL
        && call.owner().asInternalName().equals("java/lang/String")
        && call.name().stringValue().equals("equals")
        && call.type().stringValue().equals("(Ljava/lang/Object;)Z");
  }
}
