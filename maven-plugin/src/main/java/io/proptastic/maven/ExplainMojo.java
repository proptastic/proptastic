package io.proptastic.maven;

import org.apache.maven.plugins.annotations.Mojo;

/**
 * {@code proptastic:explain}: says what proptastic knows of a property from its last run, as {@code
 * proptastic explain} does.
 */
@Mojo(name = "explain", threadSafe = true)
public class ExplainMojo extends ProptasticMojo {}
