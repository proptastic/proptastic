package io.proptastic.generate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The processor behind {@code @StepBuilder}, run by javac on sources written here. */
class StepBuilderProcessorTest {
  @TempDir Path dir;

  /** What a compile of {@code sources} said, its errors, and where its classes went. */
  private record Compiled(boolean ok, List<String> errors, Path classes, Path generated) {}

  private Compiled compile(String... sources) throws IOException {
    var src = Files.createDirectories(dir.resolve("src/bank"));
    var files = new ArrayList<Path>();
    for (var source : sources) {
      var name = source.replaceAll("(?s).*?(?:interface|class) (?<name>\\w+).*", "${name}");
      files.add(Files.writeString(src.resolve(name + ".java"), "package bank;\n\n" + source));
    }
    var classes = Files.createDirectories(dir.resolve("classes"));
    var generated = Files.createDirectories(dir.resolve("generated"));
    var compiler = ToolProvider.getSystemJavaCompiler();
    var diagnostics = new DiagnosticCollector<JavaFileObject>();
    try (var manager = compiler.getStandardFileManager(diagnostics, Locale.ROOT, null)) {
      var options =
          List.of(
              "-classpath", System.getProperty("java.class.path"),
              "-d", classes.toString(),
              "-s", generated.toString(),
              "-processor", StepBuilderProcessor.class.getName());
      var task =
          compiler.getTask(
              null,
              manager,
              diagnostics,
              options,
              null,
              manager.getJavaFileObjectsFromPaths(files));
      boolean ok = task.call();
      var errors =
          diagnostics.getDiagnostics().stream()
              .filter(diagnostic -> diagnostic.getKind() == Diagnostic.Kind.ERROR)
              .map(diagnostic -> diagnostic.getMessage(Locale.ROOT))
              .collect(Collectors.toList());
      return new Compiled(ok, errors, classes, generated);
    }
  }

  private static final String BANKING =
      """
      @io.proptastic.StepBuilder
      public interface Banking {
        void deposit(String to, long amount);

        void withdraw(String from, long amount);

        void reset();
      }
      """;

  private static final String ACCOUNTS =
      """
      public final class Accounts implements Banking, java.util.function.Supplier<String> {
        private final java.util.Map<String, Long> balances = new java.util.TreeMap<>();

        public void deposit(String to, long amount) {
          balances.merge(to, amount, Long::sum);
        }

        public void withdraw(String from, long amount) {
          balances.merge(from, -amount, Long::sum); // the bug: no check
        }

        public void reset() {
          balances.clear();
        }

        public boolean noneBelowZero() {
          return balances.values().stream().allMatch(cents -> cents >= 0);
        }

        @Override
        public String get() {
          return String.valueOf(
              io.proptastic.Proptastic.forAll(
                      BankingSteps.steps(Accounts::new)
                          .deposit(io.proptastic.Proptastic.elements("alice"),
                              io.proptastic.Proptastic.longs().atLeast(1).atMost(5))
                          .withdraw(io.proptastic.Proptastic.elements("alice"),
                              io.proptastic.Proptastic.longs().atLeast(1).atMost(5))
                          .reset()
                          .invariant("no balance goes below zero", Accounts::noneBelowZero))
                  .seed(0x5eed));
        }

        public static void found() {
          io.proptastic.Proptastic.forAll(
                  BankingSteps.steps(Accounts::new)
                      .deposit(io.proptastic.Proptastic.elements("alice"),
                          io.proptastic.Proptastic.longs().atLeast(1).atMost(5))
                      .withdraw(io.proptastic.Proptastic.elements("alice"),
                          io.proptastic.Proptastic.longs().atLeast(1).atMost(5))
                      .invariant("no balance goes below zero", Accounts::noneBelowZero))
              .seed(0x5eed)
              .check();
        }

        public static void pinned() {
          io.proptastic.Proptastic.forAll(
                  BankingSteps.steps(Accounts::new)
                      .deposit(io.proptastic.Proptastic.elements("alice"),
                          io.proptastic.Proptastic.longs().atLeast(1).atMost(5))
                      .withdraw(io.proptastic.Proptastic.elements("alice"),
                          io.proptastic.Proptastic.longs().atLeast(1).atMost(5))
                      .reset()
                      .invariant("no balance goes below zero", Accounts::noneBelowZero))
              .example(BankingStep.withdraw("alice", 1L))
              .tries(0)
              .check();
        }
      }
      """;

  @Test
  void anInterfacesMethodsBecomeTypedStepsAndPins() throws Exception {
    var compiled = compile(BANKING, ACCOUNTS);
    assertEquals(List.of(), compiled.errors());
    assertTrue(compiled.ok());
    assertTrue(Files.exists(compiled.generated().resolve("bank/BankingSteps.java")));
    var pins = Files.readString(compiled.generated().resolve("bank/BankingStep.java"));
    assertTrue(pins.contains("public static io.proptastic.core.Step reset() {"), pins);
    try (var loader =
        new URLClassLoader(
            new java.net.URL[] {compiled.classes().toUri().toURL()}, getClass().getClassLoader())) {
      var found = failure(loader, "found");
      assertTrue(found.contains("pin it: .example(BankingStep.withdraw(\"alice\", 1L))"), found);
      var pinned = failure(loader, "pinned");
      assertTrue(
          pinned.startsWith(
              "invariant \"no balance goes below zero\" broke after step 1: withdraw(\"alice\", 1)"
                  + "\n\nanInterfacesMethodsBecomeTypedStepsAndPins failed on example 1 of 1"),
          pinned);
      @SuppressWarnings("unchecked") // Accounts is a Supplier<String>, as its source says
      var accounts =
          (Supplier<String>) loader.loadClass("bank.Accounts").getConstructor().newInstance();
      assertTrue(accounts.get().startsWith("io.proptastic.StatefulProperty"), accounts.get());
    }
  }

  /** The message of what {@code bank.Accounts.method()} threw. */
  private static String failure(ClassLoader loader, String method)
      throws ReflectiveOperationException {
    var called = loader.loadClass("bank.Accounts").getMethod(method);
    var thrown =
        org.junit.jupiter.api.Assertions.assertThrows(
            java.lang.reflect.InvocationTargetException.class, () -> called.invoke(null));
    return String.valueOf(thrown.getCause().getMessage());
  }

  @Test
  void whatCantBeAStepIsAnErrorSayingWhy() throws IOException {
    var compiled =
        compile(
            """
            @io.proptastic.StepBuilder
            interface Odd {
              void twice(int count);

              void twice(long count);

              <T> void generic(T value);

              void when();

              void many(int a, int b, int c, int d, int e, int f, int g);

              default void notAStep() {}
            }
            """);
    assertEquals(
        List.of(
            "two steps called twice: a pin names a step by its name",
            "a step can't be generic: each argument is drawn from a typed domain",
            "a step can't be called when: the steps class has one already",
            "a step takes at most 6 arguments, as .step(…) does"),
        compiled.errors());
    assertTrue(Files.notExists(compiled.generated().resolve("bank/OddSteps.java")));
  }

  @Test
  void onlyAnInterfaceWithStepsHasThem() throws IOException {
    assertEquals(
        List.of("@StepBuilder goes on an interface: its methods are the steps"),
        compile("@io.proptastic.StepBuilder\nclass NotOne {}\n").errors());
  }

  @Test
  void anInterfaceWithNoStepOrAGenericOneIsRefused() throws IOException {
    assertEquals(
        List.of("@StepBuilder's interface has no abstract method, so no step to take"),
        compile("@io.proptastic.StepBuilder\ninterface Empty {}\n").errors());
  }

  @Test
  void aGenericInterfaceIsRefused() throws IOException {
    assertEquals(
        List.of("@StepBuilder's interface can't be generic: a step's arguments are typed"),
        compile("@io.proptastic.StepBuilder\ninterface Of<T> {\n  void add(T value);\n}\n")
            .errors());
  }
}
