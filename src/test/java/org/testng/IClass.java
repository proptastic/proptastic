package org.testng;

/** Stands in for TestNG's word for a test's class. */
public interface IClass {
  /** The class itself. */
  Class<?> getRealClass();
}
