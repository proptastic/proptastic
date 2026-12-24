/// Property-based testing inside a plain test: say what must hold for every input, and proptastic
/// finds the input where it doesn't, shrunk to the smallest.
///
/// A test module says `requires io.proptastic;`, and opens to it the packages whose records a
/// property draws, which it makes by their constructors.
module io.proptastic {
  // Annotations only, and in no POM of ours: were they transitive, a module without them wouldn't
  // compile.
  requires static com.google.errorprone.annotations;
  requires static org.jspecify;
  // For RunningTestListener, which JUnit's Platform finds by its service file on the class path. It
  // isn't provided here: a module that provides a service doesn't start where the service's own
  // module is missing, as in a program without JUnit.
  requires static org.junit.platform.launcher;
  // The steps generated for a test's module carry its @Generated.
  requires transitive java.compiler;
  requires transitive org.opentest4j;

  exports io.proptastic;
  exports io.proptastic.bounds;
  exports io.proptastic.core;
  exports io.proptastic.paths;
  exports io.proptastic.serials;

  provides javax.annotation.processing.Processor with
      io.proptastic.generate.StepBuilderProcessor;
}
