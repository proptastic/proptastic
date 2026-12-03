package io.proptastic.agent.classfile;

import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeModel;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.Label;
import java.lang.classfile.instruction.BranchInstruction;
import java.lang.classfile.instruction.LabelTarget;
import java.lang.classfile.instruction.LookupSwitchInstruction;
import java.lang.classfile.instruction.TableSwitchInstruction;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * One method's code with coverage probes, for fuzz (decision 66): one at its entry and one at each
 * place control can jump to, each side of a branch, each switch case and each exception handler, so
 * every edge between blocks passes a probe. A probe is {@code Probes.hit(id)}, its id a hash of the
 * class, the method and the probe's place among the method's, so it's the same in every run,
 * whatever loads first.
 */
final class Probed implements CodeTransform {
  private static final MethodTypeDesc HIT =
      MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_int);

  /** How many probes have been added in this JVM: the denominator fuzz reports branches over. */
  static final AtomicLong ADDED = new AtomicLong();

  private final String method;
  private final Set<Label> targets;
  private int next;

  private Probed(String method, Set<Label> targets) {
    this.method = method;
    this.targets = targets;
  }

  /** The probes for {@code code}, a method named {@code method}: its class, name and descriptor. */
  static Probed of(String method, CodeModel code) {
    var targets = new HashSet<Label>();
    for (var element : code) {
      if (element instanceof BranchInstruction branch) {
        targets.add(branch.target());
      } else if (element instanceof TableSwitchInstruction table) {
        targets.add(table.defaultTarget());
        table.cases().forEach(each -> targets.add(each.target()));
      } else if (element instanceof LookupSwitchInstruction lookup) {
        targets.add(lookup.defaultTarget());
        lookup.cases().forEach(each -> targets.add(each.target()));
      }
    }
    code.exceptionHandlers().forEach(handler -> targets.add(handler.handler()));
    return new Probed(method, targets);
  }

  @Override
  public void atStart(CodeBuilder builder) {
    probe(builder);
  }

  @Override
  public void accept(CodeBuilder builder, CodeElement element) {
    builder.with(element);
    if (element instanceof LabelTarget target && targets.contains(target.label())) {
      probe(builder);
    } else if (element instanceof BranchInstruction branch && conditional(branch)) {
      // the side not taken falls through with no label: a probe of its own tells it apart
      probe(builder);
    }
  }

  private static boolean conditional(BranchInstruction branch) {
    var opcode = branch.opcode();
    return opcode != java.lang.classfile.Opcode.GOTO && opcode != java.lang.classfile.Opcode.GOTO_W;
  }

  private void probe(CodeBuilder builder) {
    builder.ldc(id(method, next++));
    builder.invokestatic(Calls.PROBES, "hit", HIT);
    ADDED.incrementAndGet();
  }

  /** Where the agent says how many probes it has added, for the library to read. */
  static final String COUNT = "proptastic.probes";

  /** A probe's id: FNV-1a over its method and its place, so it's stable across runs. */
  static int id(String method, int place) {
    int hash = 0x811c9dc5;
    for (var each : (method + "#" + place).getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
      hash = (hash ^ (each & 0xff)) * 0x01000193;
    }
    return hash;
  }
}
