package io.proptastic.maven;

import org.apache.maven.plugins.annotations.Mojo;

/**
 * {@code proptastic:example}: lists the counterexamples waiting, or pins, proposes or removes one,
 * as {@code proptastic example} does.
 */
@Mojo(name = "example", threadSafe = true)
public class ExampleMojo extends ProptasticMojo {}
