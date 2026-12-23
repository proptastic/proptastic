- **proptastic is a Java module, `io.proptastic`, and the internet module is
  `io.proptastic.internet`.** A test that's a module says `requires io.proptastic;`, and
  `opens your.package to io.proptastic;` where a property draws its records. If you wrote
  `requires proptastic;`, the name Java made up from the jar's, change it to `io.proptastic`. A
  test on the class path changes nothing. `proptastic-kotlin` stays on the class path, as it shares
  the library's package.
