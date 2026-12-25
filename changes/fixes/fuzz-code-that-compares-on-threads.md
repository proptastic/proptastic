- **`proptastic fuzz` no longer fails code for comparing on several threads.** What a search keeps of
  the comparisons the code makes could overrun when threads compared at once, and threw
  `ArrayIndexOutOfBoundsException` inside the code, which fuzz then reported as a counterexample.
