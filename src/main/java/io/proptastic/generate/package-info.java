/**
 * The annotation processor behind {@link io.proptastic.StepBuilder}: it reads an interface of steps
 * and writes the typed classes a stateful test takes and pins them with. Nothing here is called
 * from a test; javac runs it.
 */
@NullMarked
package io.proptastic.generate;

import org.jspecify.annotations.NullMarked;
