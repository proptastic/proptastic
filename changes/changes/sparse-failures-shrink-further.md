- **A failure only a few inputs cause shrinks to the nearest one.** `forAll(dates())` failing on
  the month ends `plusMonths(1)` clamps shrank to 2001-01-29 from about two seeds in three, and
  stopped at a 31 May from the rest; a year failing every 400th stopped at 1200, 2000 or 2800 about
  half the time. Both now reach 2001-01-29 and 400 from every seed tried, at about 20% more shrink
  runs. A seed draws the same inputs as before, but the counterexample it shrinks to, its pin line
  and the counterexample it saves can differ: a rerun line printed before this release finds the
  same failure and may report a smaller one.
