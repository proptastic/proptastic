- **A Spock feature's inputs are named.** A Groovy closure reaches proptastic as a proxy around it,
  not as a lambda, so its parameter names weren't found and the counterexample read `[0, 0]`. They
  come from the closure's `doCall` now, which groovyc compiles with the same debug information
  javac does: `shrunk counterexample: xs = [0, 0]`.
