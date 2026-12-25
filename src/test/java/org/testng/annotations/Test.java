package org.testng.annotations;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/** Stands in for TestNG's mark on a test: scripts/frameworks.sh runs the real one. */
@Retention(RetentionPolicy.RUNTIME)
public @interface Test {}
