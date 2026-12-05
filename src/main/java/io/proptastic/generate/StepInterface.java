package io.proptastic.generate;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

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

  /** {@code bank.BankingStep}: the class of one step, as source names it from anywhere. */
  String qualifiedStepClass() {
    return packageName.isEmpty() ? stepClass() : packageName + "." + stepClass();
  }

  /** The names of the handles a step keeps or draws, in the order the steps first name them. */
  Set<String> handles() {
    var names = new LinkedHashSet<String>();
    for (var step : steps) {
      if (!step.keeps().isEmpty()) {
        names.add(step.keeps());
      }
      step.parameters().stream()
          .filter(parameter -> !parameter.handle().isEmpty())
          .forEach(parameter -> names.add(parameter.handle()));
    }
    return names;
  }

  /**
   * A step: the method's name, each parameter's name, type as source names it, and type as a domain
   * draws it, a primitive boxed; and the handles it keeps what it returns as, if any.
   *
   * @param name the method's name, the step's
   * @param parameters its parameters, in order
   * @param keeps the name of the handles it keeps its return as, {@code @Handle("account")}, or
   *     empty
   * @param returned the type it returns, a primitive boxed, as the handles it keeps hold it
   */
  record StepMethod(String name, List<Parameter> parameters, String keeps, String returned) {}

  /**
   * One parameter of a step.
   *
   * @param name as the interface names it
   * @param type as source names it: {@code long}, {@code java.util.List<java.lang.String>}
   * @param drawn the type a domain draws for it: {@code java.lang.Long}
   * @param handle the name of the handles it's drawn from, {@code @Handle("account")}, or empty for
   *     a domain
   */
  record Parameter(String name, String type, String drawn, String handle) {}
}
