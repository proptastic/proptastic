package io.proptastic.generate;

import io.proptastic.generate.StepInterface.Parameter;
import io.proptastic.generate.StepInterface.StepMethod;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.RoundEnvironment;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.PrimitiveType;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.tools.Diagnostic;

/**
 * Writes the typed steps of each interface marked {@code @StepBuilder}: {@code BankingSteps} and
 * {@code BankingStep} beside {@code Banking}. Every abstract method is a step. One it can't make a
 * step of is a compile error on that method, saying why, and nothing is written for its interface.
 */
public final class StepBuilderProcessor extends AbstractProcessor {
  private static final String ANNOTATION = "io.proptastic.StepBuilder";

  /** The most arguments a step takes, as {@code Steps.step} has overloads for. */
  private static final int MOST_ARGUMENTS = 6;

  /** Names the generated steps class already has: a step can't take one. */
  private static final Set<String> TAKEN = Set.of("steps", "step", "when", "invariant", "script");

  @Override
  public Set<String> getSupportedAnnotationTypes() {
    return Set.of(ANNOTATION);
  }

  @Override
  public SourceVersion getSupportedSourceVersion() {
    return SourceVersion.latestSupported();
  }

  @Override
  public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment round) {
    var annotation = processingEnv.getElementUtils().getTypeElement(ANNOTATION);
    if (annotation == null) {
      return false;
    }
    for (var marked : round.getElementsAnnotatedWith(annotation)) {
      read(marked).ifPresent(this::write);
    }
    return false; // another processor may read @StepBuilder too
  }

  /** The interface's steps, or nothing when one can't be a step, each reason reported. */
  private Optional<StepInterface> read(Element marked) {
    if (marked.getKind() != ElementKind.INTERFACE) {
      return error(marked, "@StepBuilder goes on an interface: its methods are the steps");
    }
    var type = (TypeElement) marked;
    if (!type.getTypeParameters().isEmpty()) {
      return error(type, "@StepBuilder's interface can't be generic: a step's arguments are typed");
    }
    var steps = new ArrayList<StepMethod>();
    var names = new HashSet<String>();
    boolean fine = true;
    for (var method : abstractMethods(type)) {
      var step = step(method, names);
      fine &= step.isPresent();
      step.ifPresent(steps::add);
    }
    if (steps.isEmpty() && fine) {
      return error(type, "@StepBuilder's interface has no abstract method, so no step to take");
    }
    return fine ? Optional.of(described(type, steps)) : Optional.empty();
  }

  private StepInterface described(TypeElement type, List<StepMethod> steps) {
    var elements = processingEnv.getElementUtils();
    var packageName = elements.getPackageOf(type).getQualifiedName().toString();
    return new StepInterface(
        packageName,
        type.getQualifiedName().toString(),
        type.getSimpleName().toString(),
        type.getModifiers().contains(Modifier.PUBLIC),
        List.copyOf(steps));
  }

  /** Every abstract method the interface has, its own and those it inherits, Object's left out. */
  private List<ExecutableElement> abstractMethods(TypeElement type) {
    var members = processingEnv.getElementUtils().getAllMembers(type);
    return ElementFilter.methodsIn(members).stream()
        .filter(method -> method.getModifiers().contains(Modifier.ABSTRACT))
        .filter(method -> !String.valueOf(method.getEnclosingElement()).equals("java.lang.Object"))
        .toList();
  }

  /** One method as a step, or nothing when it can't be one, the reason reported. */
  private Optional<StepMethod> step(ExecutableElement method, Set<String> names) {
    var name = method.getSimpleName().toString();
    if (!names.add(name)) {
      return error(method, "two steps called " + name + ": a pin names a step by its name");
    }
    if (TAKEN.contains(name)) {
      return error(method, "a step can't be called " + name + ": the steps class has one already");
    }
    if (!method.getTypeParameters().isEmpty()) {
      return error(method, "a step can't be generic: each argument is drawn from a typed domain");
    }
    if (method.getParameters().size() > MOST_ARGUMENTS) {
      return error(
          method, "a step takes at most " + MOST_ARGUMENTS + " arguments, as .step(…) does");
    }
    var parameters = new ArrayList<Parameter>();
    for (var parameter : method.getParameters()) {
      var type = parameter.asType();
      parameters.add(
          new Parameter(parameter.getSimpleName().toString(), type.toString(), drawn(type)));
    }
    return Optional.of(new StepMethod(name, List.copyOf(parameters)));
  }

  /** The type a domain draws for a parameter: a primitive's box, else the type itself. */
  private String drawn(TypeMirror type) {
    if (type.getKind().isPrimitive()) {
      var types = processingEnv.getTypeUtils();
      return types.boxedClass((PrimitiveType) type).getQualifiedName().toString();
    }
    return type.toString();
  }

  private void write(StepInterface steps) {
    var prefix = steps.packageName().isEmpty() ? "" : steps.packageName() + ".";
    source(prefix + steps.stepsClass(), StepSources.steps(steps));
    source(prefix + steps.stepClass(), StepSources.step(steps));
  }

  private void source(String name, String text) {
    try (var writer = processingEnv.getFiler().createSourceFile(name).openWriter()) {
      writer.write(text);
    } catch (IOException e) {
      throw new UncheckedIOException("couldn't write " + name, e);
    }
  }

  private <T> Optional<T> error(Element element, String message) {
    processingEnv.getMessager().printMessage(Diagnostic.Kind.ERROR, message, element);
    return Optional.empty();
  }
}
