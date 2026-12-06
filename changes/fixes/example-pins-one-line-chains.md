- **`example` pins a chain kept on one line.** google-java-format keeps a short chain on one line,
  `forAll(…).check(x -> {`, and `example` refused it, printing the line to paste. It now breaks the
  chain before the pin's place, as the formatter would, and puts a pin past 100 columns' `.via(…)`
  on a line of its own. `--remove` finds a pin wherever the formatter has since moved it, on one
  line or several.
