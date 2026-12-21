- **The agent no longer ends a JDK 17 to 23 test JVM.** It was built for JDK 24 throughout, so an
  older JVM couldn't load its premain and stopped before any test with an
  `UnsupportedClassVersionError`. The premain is now built for 17: below 24 the tests run, nothing
  is rewritten, and the agent says so, as its reference page said it would.
