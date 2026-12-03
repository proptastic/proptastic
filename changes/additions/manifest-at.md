- **The manifest says where each property starts.** Each line of `properties.json` gains `at`,
  the file and line where `forAll(…)` was called, such as
  `{"path": "com/example/SortTest.java", "line": 15}`, so a tool can select a property by its
  line and find the chain to pin an example in.
