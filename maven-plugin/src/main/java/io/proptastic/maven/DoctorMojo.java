package io.proptastic.maven;

import org.apache.maven.plugins.annotations.Mojo;

/**
 * {@code proptastic:doctor}: says what's wrong with the project's setup and its properties, and
 * what fixes each, as {@code proptastic doctor} does.
 */
@Mojo(name = "doctor", threadSafe = true)
public class DoctorMojo extends ProptasticMojo {
  @Override
  String failed(int exit) {
    return "something is broken, as doctor says";
  }
}
