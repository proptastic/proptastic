package io.proptastic.generate;

import java.util.List;

/**
 * An interface of steps, as the processor read it: where the generated classes go, what they're
 * called, and each step.
 *
 * @param packageName the interface's package, which the generated classes share, or empty
 * @param type the interface as source names it from anywhere: {@code stateful.Banking}
 * @param simpleName the interface's own name, {@code Banking}, which the generated classes start
 *     with
 * @param visible whether the interface is public, so the generated classes are too
 * @param steps each step, in the order the interface declares them
 */
record StepInterface(
    String packageName, String type, String simpleName, boolean visible, List<StepMethod> steps) {

  /** {@code BankingSteps}: the steps, a {@code Steps} with a typed method for each. */
  String stepsClass() {
    return simpleName + "Steps";
  }

  /** {@code BankingStep}: one step, for a pin. */
  String stepClass() {
    return simpleName + "Step";
  }

  /**
   * A step: the method's name, and each parameter's name, type as source names it, and type as a
   * domain draws it, a primitive boxed.
   *
   * @param name the method's name, the step's
   * @param parameters its parameters, in order
   */
  record StepMethod(String name, List<Parameter> parameters) {}

  /**
   * One parameter of a step.
   *
   * @param name as the interface names it
   * @param type as source names it: {@code long}, {@code java.util.List<java.lang.String>}
   * @param drawn the type a domain draws for it: {@code java.lang.Long}
   */
  record Parameter(String name, String type, String drawn) {}
}
