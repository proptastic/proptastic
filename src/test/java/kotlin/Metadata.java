package kotlin;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/**
 * A stand-in for the mark Kotlin's compiler puts on every class, so a test can write a class as
 * Kotlin compiles one. proptastic reads Kotlin's classes by their shape and this annotation's name
 * alone, with no Kotlin library; there is none on the test classpath for this to clash with.
 */
@Retention(RetentionPolicy.RUNTIME)
public @interface Metadata {}
