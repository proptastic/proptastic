package com.example;

import io.proptastic.StepBuilder;

/** A counter's steps, from which proptastic's processor writes CountingSteps and CountingStep. */
@StepBuilder
public interface Counting {
  void add(int amount);

  void reset();
}
