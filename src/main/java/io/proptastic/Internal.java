package io.proptastic;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Public only so proptastic's own code can reach it, never a test: what the agent's rewritten code
 * and fuzz's worker call, what a step builder's generated classes are built on, and what the
 * commands share with the library. It may change or go in any release, a patch included. What this
 * reference shows is the API a test is written against, kept from one release to the next; what
 * this marks, it leaves out.
 *
 * <p>Kept at run time, so a test can hold the reference and the classes to the same line.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD, ElementType.CONSTRUCTOR, ElementType.FIELD})
public @interface Internal {}
