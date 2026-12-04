package io.proptastic.maven;

import org.apache.maven.plugins.annotations.Mojo;

/**
 * {@code proptastic:run}: runs the properties through Surefire and Failsafe and summarises them, as
 * {@code proptastic run} does.
 */
@Mojo(name = "run", threadSafe = true)
public class RunMojo extends ProptasticMojo {}
