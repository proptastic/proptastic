package io.proptastic.core;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/**
 * Two tests as TestNG marks them: its {@code @Test}, known by its simple name, says what a test is
 * shown by in its {@code description}.
 */
final class TestNgLikeSuite {
  /** Stands in for TestNG's {@code org.testng.annotations.Test}. */
  @Retention(RetentionPolicy.RUNTIME)
  @interface Test {
    String description() default "";
  }

  /** Another framework's mark with a description, which says nothing of a test's name. */
  @Retention(RetentionPolicy.RUNTIME)
  @interface Note {
    String description();
  }

  @Test(description = "sorting keeps every element")
  static Caller described() {
    return Caller.find();
  }

  @Test
  static Caller undescribed() {
    return Caller.find();
  }

  @Test
  @Note(description = "flaky on Windows")
  static Caller noted() {
    return Caller.find();
  }
}
