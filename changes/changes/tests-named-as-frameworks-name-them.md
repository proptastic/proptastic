- **A property is named for its test in Spock, Kotest and a plain `main`.** Spock's report called
  every property `fromCache`, the Groovy runtime's frame, and saved each feature's failure under the
  same id, so one feature's replayed in the next; Kotest's called it `invokeSuspend`; and both
  printed a rerun line that found no tests. A Spock feature is now named as its spec names it
  (`sort keeps the size`) and rerun by that name. A Kotest test, whose name isn't on the stack, is
  named by its spec's file and line (`SortSpec.kt:11`) and rerun with its spec. A property in a
  plain `main` is named with its line, `main (SortCheck.java:13)`, so two in one method have ids of
  their own.
