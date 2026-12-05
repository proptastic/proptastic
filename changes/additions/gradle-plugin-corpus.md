- **The Gradle plugin keeps the corpus.** `./gradlew proptasticCorpus` shows, merges and prunes
  `.proptastic/corpus/` as `proptastic corpus` does, and prints what it prints:
  `-Pproptastic.merge=ci-corpus` copies CI's in, `-Pproptastic.prune` drops orphans, the stale
  entries that no longer decode, those a minimal cover doesn't need and those past 16 a property.
  A prune of stale entries runs their properties first, through their test task, so the library
  re-keys those that still decode (decision 102).
