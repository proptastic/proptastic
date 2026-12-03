- **The docs' spec tests no longer fail now and then.** Spec Reserve's `Expire` takes three steps
  on one order, so about 1 run of these tests in 1,500 drew none of it, and the "never came up"
  check failed it. They're seeded, so every build draws the runs the pages show.
