- **The spike's leftovers are gone.** The fluent spike's two results write-ups, `RESULTS.md` and
  `RESULTS-CORPUS.md`, and `sample/`, the Gradle build it ran mutastic on, which nothing builds or
  tests now (mutastic keeps its own proptastic sample), are removed, as is a Maven build's output
  under `sample-maven/target` that was committed by mistake. That output had kept
  `SurefireProperties.eventsGoUnderTarget` passing on a file named the old way; it now looks for
  the events file decision 90 names. `VOCABULARY.md` links the docs pages in place of design notes
  on one machine.
