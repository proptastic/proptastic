package io.proptastic.core;

/**
 * Two features as Spock compiles them: methods named by position ({@code $spock_feature_0_0}),
 * their names in an annotation, which is how a feature is found.
 */
final class SpockLikeSpec {
  @FeatureMetadata(name = "sort keeps the size")
  Caller feature0() {
    return Caller.find();
  }

  @FeatureMetadata(name = "sort keeps the order")
  Caller feature1() {
    return Caller.find();
  }
}
