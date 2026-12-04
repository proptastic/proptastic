- **Internet values, the `internet` module (provisional).** `ipAddresses()`, `domains()`, `emails()`
  and `urls()`, in the jar `io.proptastic:proptastic-internet`, each drawn by construction in a
  profile it names: RFC 1123 host names, emails both RFC 5322's dot-atom and HTML accept, and URLs a
  WHATWG parser leaves as they are. A failure shrinks to `0.0.0.0`, `a.com`, `a@a.com` and
  `https://a.com/` (decision 92).
