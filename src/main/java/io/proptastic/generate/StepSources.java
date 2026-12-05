package io.proptastic.generate;

import io.proptastic.core.Plain;
import io.proptastic.generate.StepInterface.Parameter;
import io.proptastic.generate.StepInterface.StepMethod;
import java.util.List;
import java.util.stream.Collectors;

/** The source of the two classes a {@code @StepBuilder} interface gets: its steps, and one step. */
final class StepSources {
  private StepSources() {}

  /** {@code BankingSteps}: a {@code Steps} on a state that implements the interface. */
  static String steps(StepInterface steps) {
    var typed =
        steps.steps().stream().map(step -> typedStep(steps, step)).collect(Collectors.joining());
    var head =
        """
        {package}/** The steps of {@link {type}}, a typed method each: what {@code forAll(…)} takes. */
        @javax.annotation.processing.Generated("io.proptastic.generate.StepBuilderProcessor")
        {public}final class {Steps}<S extends {type}> extends io.proptastic.Steps<S> {
          private {Steps}(java.util.function.Supplier<? extends S> start) {
            super(start, "{Step}");
          }

          /** Steps on a state from {@code start}, each try on a new one. */
          public static <S extends {type}> {Steps}<S> steps(java.util.function.Supplier<? extends S> start) {
            return new {Steps}<>(start);
          }
        """;
    return filled(head, steps) + typed + narrowed(steps.stepsClass()) + "}\n";
  }

  /** {@code template} with the interface's names in place of {@code {type}}, {@code {Steps}}, … */
  private static String filled(String template, StepInterface steps) {
    return template
        .replace("{package}", header(steps))
        .replace("{public}", visibility(steps))
        .replace("{type}", steps.type())
        .replace("{Steps}", steps.stepsClass())
        .replace("{Step}", steps.stepClass());
  }

  /** {@code BankingStep}: a static method for each step, which pins it. */
  static String step(StepInterface steps) {
    var pins = steps.steps().stream().map(step -> pin(steps, step)).collect(Collectors.joining());
    return Plain.format(
        """
        %s/** One step of {@link %s}, for {@code .example(…)}, as a failure's pin line writes it. */
        @javax.annotation.processing.Generated("io.proptastic.generate.StepBuilderProcessor")
        %sfinal class %s {
          private %s() {}
        %s}
        """,
        header(steps), steps.type(), visibility(steps), steps.stepClass(), steps.stepClass(), pins);
  }

  /** {@code deposit("alice", 1L)}: the step, pinned, as {@code BankingStep} prints it. */
  private static String pin(StepInterface steps, StepMethod step) {
    return Plain.format(
        """

          /** The step {@link %s#%s}, pinned. */
          public static io.proptastic.core.Step %s(%s) {
            return new io.proptastic.core.Step("%s", %s, "%s");
          }
        """,
        steps.type(),
        step.name(),
        step.name(),
        declared(step.parameters()),
        step.name(),
        argumentList(step.parameters()),
        steps.stepClass());
  }

  /** {@code deposit(Argument<…, String> to, …)}: the step, what it draws from typed. */
  private static String typedStep(StepInterface steps, StepMethod step) {
    var parameters = step.parameters();
    var state = stateName(parameters);
    // the lambda's own names for what was drawn: a lambda can't reuse the method's
    var drawn = joined(parameters, parameter -> "drawn" + capitalized(parameter.name()));
    var method =
        """

          /** The step {@link {type}#{name}}, each argument drawn from its domain. */
          public {Steps}<S> {name}({domains}) {
            step("{name}"{domainNames}, {lambda} -> {state}.{name}({drawn}));
            return this;
          }
        """;
    return filled(method, steps)
        .replace("{name}", step.name())
        .replace("{domains}", joined(parameters, StepSources::domain))
        .replace(
            "{domainNames}", parameters.isEmpty() ? "" : ", " + joined(parameters, Parameter::name))
        .replace("{lambda}", parameters.isEmpty() ? state : "(" + state + ", " + drawn + ")")
        .replace("{state}", state)
        .replace("{drawn}", drawn);
  }

  /**
   * {@code io.proptastic.Argument<? super S, java.lang.Long> amount}: what a parameter is drawn
   * from, a domain or handles.
   */
  private static String domain(Parameter parameter) {
    return "io.proptastic.Argument<? super S, " + parameter.drawn() + "> " + parameter.name();
  }

  /** {@code .when} and {@code .invariant}, returning the generated class, so its steps follow. */
  private static String narrowed(String name) {
    return Plain.format(
        """

          @Override
          public %s<S> when(io.proptastic.Steps.Precondition<S> holds) {
            super.when(holds);
            return this;
          }

          @Override
          public %s<S> invariant(String name, io.proptastic.Steps.Holds<S> holds) {
            super.invariant(name, holds);
            return this;
          }
        """,
        name, name);
  }

  /** The state's name in a step's lambda: {@code state}, unless a parameter has it. */
  private static String stateName(List<Parameter> parameters) {
    var name = "state";
    while (named(parameters, name)) {
      name = "the" + capitalized(name);
    }
    return name;
  }

  private static String capitalized(String name) {
    return Character.toUpperCase(name.charAt(0)) + name.substring(1);
  }

  private static boolean named(List<Parameter> parameters, String name) {
    return parameters.stream().anyMatch(parameter -> parameter.name().equals(name));
  }

  private static String joined(
      List<Parameter> parameters, java.util.function.Function<Parameter, String> each) {
    return parameters.stream().map(each).collect(Collectors.joining(", "));
  }

  private static String declared(List<Parameter> parameters) {
    return joined(parameters, parameter -> parameter.type() + " " + parameter.name());
  }

  /** {@code java.util.Arrays.asList(to, amount)}: the arguments as a step holds them. */
  private static String argumentList(List<Parameter> parameters) {
    return parameters.isEmpty()
        ? "java.util.List.of()"
        : "java.util.Arrays.asList("
            + joined(parameters, parameter -> "(Object) " + parameter.name())
            + ")";
  }

  private static String header(StepInterface steps) {
    return steps.packageName().isEmpty() ? "" : "package " + steps.packageName() + ";\n\n";
  }

  private static String visibility(StepInterface steps) {
    return steps.visible() ? "public " : "";
  }
}
