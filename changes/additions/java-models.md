- **A model written in Java takes a few lines.** `Model.serve(name, outcomes, values -> answer(…))`,
  called from the model's `main`, speaks the model protocol: its first line, each try's values read
  as JSON, and each answer written, a function that throws said as the model's error. A test
  follows it with `java(TheModel.class)`, with no `java -cp …` to write (decision 104).
