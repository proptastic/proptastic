package io.proptastic.maven;

import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.ResolutionScope;

/**
 * {@code proptastic:fuzz}: searches the properties for a counterexample, coverage-guided where
 * Maven's JDK lets it, as {@code proptastic fuzz} does.
 */
@Mojo(name = "fuzz", threadSafe = true, requiresDependencyResolution = ResolutionScope.TEST)
public class FuzzMojo extends ProptasticMojo {}
