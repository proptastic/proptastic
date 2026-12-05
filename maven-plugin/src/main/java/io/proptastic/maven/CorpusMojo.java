package io.proptastic.maven;

import org.apache.maven.plugins.annotations.Mojo;

/**
 * {@code proptastic:corpus}: shows, merges or prunes the inputs kept in the corpus, as {@code
 * proptastic corpus} does.
 */
@Mojo(name = "corpus", threadSafe = true)
public class CorpusMojo extends ProptasticMojo {}
