package io.proptastic.core;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/** Stands in for Spock's mark on a feature method: {@code Caller} knows it by its simple name. */
@Retention(RetentionPolicy.RUNTIME)
@interface FeatureMetadata {
  String name();
}
