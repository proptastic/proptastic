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

  @Test(description = "sorting keeps every element")
  static Caller described() {
    return Caller.find();
  }

  @Test
  static Caller undescribed() {
    return Caller.find();
  }
}
