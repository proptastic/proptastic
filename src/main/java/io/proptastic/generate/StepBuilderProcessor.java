package io.proptastic.generate;

import io.proptastic.Internal;
import io.proptastic.generate.StepInterface.Parameter;
import io.proptastic.generate.StepInterface.StepMethod;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.RoundEnvironment;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.PrimitiveType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.tools.Diagnostic;

/**
 * Writes the typed steps of each interface marked {@code @StepBuilder}: {@code BankingSteps} and
 * {@code BankingStep} beside {@code Banking}. Every abstract method is a step. One it can't make a
 * step of is a compile error on that method, saying why, and nothing is written for its interface.
 * A method or parameter marked {@code @Handle("account")} keeps or draws the handles of that name,
 * and {@code BankingStep} gets a reference to one, {@code account(1)}, for a pin.
 */
@Internal
public final class StepBuilderProcessor extends AbstractProcessor {
  private static final String ANNOTATION = "io.proptastic.StepBuilder";

  private static final String HANDLE = "io.proptastic.Handle";

  /** A name a handle's number can follow and still read as one word, as {@code Handles} takes. */
  private static final Pattern HANDLE_NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_]*(?<![0-9])");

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
    boolean fine = steps(abstractMethods(type), steps);
    if (steps.isEmpty() && fine) {
      return error(type, "@StepBuilder's interface has no abstract method, so no step to take");
    }
    return fine ? Optional.of(described(type, steps)) : Optional.empty();
  }

  /** Whether each of {@code methods} is a step, each added to {@code steps}; why not reported. */
  private boolean steps(List<ExecutableElement> methods, List<StepMethod> steps) {
    var names = new HashSet<String>();
    var handles = new HashMap<String, String>();
    boolean fine = true;
    for (var method : methods) {
      var step = step(method, names, handles);
      fine &= step.isPresent();
      step.ifPresent(steps::add);
    }
    for (var method : methods) {
      fine &= apartFrom(method, handles);
    }
    return fine;
  }

  /** Whether a step's name is no handles' name, which the class of one step has a method for. */
  private boolean apartFrom(ExecutableElement method, Map<String, String> handles) {
    var name = method.getSimpleName().toString();
    if (!handles.containsKey(name)) {
      return true;
    }
    error(
        method,
        "a step and the handles are both called " + name + ": a pin calls each by its name");
    return false;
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

  /**
   * One method as a step, or nothing when it can't be one, the reason reported; {@code handles}
   * gains the type of each handles it names.
   */
  private Optional<StepMethod> step(
      ExecutableElement method, Set<String> names, Map<String, String> handles) {
    var refused = refusal(method, names);
    if (refused.isPresent()) {
      return error(method, refused.get());
    }
    var parameters = new ArrayList<Parameter>();
    boolean fine = true;
    for (var parameter : method.getParameters()) {
      var read = parameter(parameter, handles);
      fine &= read.isPresent();
      read.ifPresent(parameters::add);
    }
    var keeps = keeps(method, handles);
    return fine && keeps.isPresent()
        ? Optional.of(
            new StepMethod(
                method.getSimpleName().toString(),
                List.copyOf(parameters),
                keeps.get(),
                drawn(method.getReturnType())))
        : Optional.empty();
  }

  /** A step's parameter, or nothing when its handles can't be, the reason reported. */
  private Optional<Parameter> parameter(Element parameter, Map<String, String> handles) {
    var type = parameter.asType();
    return handle(parameter, drawn(type), handles)
        .map(
            handle ->
                new Parameter(
                    parameter.getSimpleName().toString(), type.toString(), drawn(type), handle));
  }

  /** Why a method can't be a step, if it can't. */
  private static Optional<String> refusal(ExecutableElement method, Set<String> names) {
    var name = method.getSimpleName().toString();
    if (!names.add(name)) {
      return Optional.of("two steps called " + name + ": a pin names a step by its name");
    }
    if (TAKEN.contains(name)) {
      return Optional.of("a step can't be called " + name + ": the steps class has one already");
    }
    if (!method.getTypeParameters().isEmpty()) {
      return Optional.of("a step can't be generic: each argument is drawn from a typed domain");
    }
    if (method.getParameters().size() > MOST_ARGUMENTS) {
      return Optional.of("a step takes at most " + MOST_ARGUMENTS + " arguments, as .step(…) does");
    }
    return Optional.empty();
  }

  /**
   * The handles a step keeps what it returns as, empty for none; nothing when it can't, the reason
   * reported.
   */
  private Optional<String> keeps(ExecutableElement method, Map<String, String> handles) {
    if (named(method).isPresent() && method.getReturnType().getKind() == TypeKind.VOID) {
      return error(
          method,
          "a step that keeps a handle returns it: " + method.getSimpleName() + " returns nothing");
    }
    return handle(method, drawn(method.getReturnType()), handles);
  }

  /**
   * The name of the handles {@code element} is marked with, holding {@code type}, empty when it
   * isn't marked; nothing when the name can't be one, the reason reported.
   */
  private Optional<String> handle(Element element, String type, Map<String, String> handles) {
    var marked = named(element);
    if (marked.isEmpty()) {
      return Optional.of("");
    }
    var name = marked.get();
    var refused = misnamed(name);
    if (refused.isPresent()) {
      return error(element, refused.get());
    }
    var known = handles.putIfAbsent(name, type);
    if (known != null && !known.equals(type)) {
      return error(
          element,
          "the handles " + name + " are " + known + " in one step and " + type + " in another");
    }
    return marked;
  }

  /** Why {@code name} can't be handles' name, if it can't. */
  private static Optional<String> misnamed(String name) {
    if (!HANDLE_NAME.matcher(name).matches()) {
      return Optional.of(
          "handles are named as a word a number can follow, such as \"account\": \"" + name + "\"");
    }
    if (SourceVersion.isKeyword(name)) {
      return Optional.of(
          "handles can't be called "
              + name
              + ": it's a Java keyword, and the pin's reference is a method");
    }
    return Optional.empty();
  }

  /** The name {@code @Handle} gives {@code element}, if it has one. */
  private static Optional<String> named(Element element) {
    for (var annotation : element.getAnnotationMirrors()) {
      var type = (TypeElement) annotation.getAnnotationType().asElement();
      if (type.getQualifiedName().contentEquals(HANDLE)) {
        return annotation.getElementValues().values().stream()
            .map(value -> String.valueOf(value.getValue()))
            .findFirst();
      }
    }
    return Optional.empty();
  }

  /** The type a domain draws for a parameter: a primitive's box, else the type itself. */
  private String drawn(TypeMirror type) {
    if (type.getKind() == TypeKind.VOID) {
      return "java.lang.Void";
    }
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
