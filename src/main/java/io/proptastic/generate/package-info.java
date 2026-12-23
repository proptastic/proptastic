/// The annotation processor behind [io.proptastic.StepBuilder]. It reads an interface of steps and
/// writes the typed classes a stateful test takes and pins them with. javac runs it; a test calls
/// nothing here.
@NullMarked
package io.proptastic.generate;

import org.jspecify.annotations.NullMarked;
