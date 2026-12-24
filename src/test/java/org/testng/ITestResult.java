package org.testng;

/** Stands in for TestNG's word for a test that's running. */
public interface ITestResult {
  /** The class it runs in. */
  IClass getTestClass();
}
