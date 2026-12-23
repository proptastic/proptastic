/// IP addresses, host names, emails and URLs for proptastic, each drawn in a profile it names: a
/// test module says `requires io.proptastic.internet;`.
module io.proptastic.internet {
  requires static org.jspecify;
  requires transitive io.proptastic;

  exports io.proptastic.internet;
}
