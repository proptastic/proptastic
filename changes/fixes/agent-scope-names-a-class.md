- **The agent's scope can name one class.** `-javaagent:proptastic-agent.jar=com/example/Ledger`
  was read as a package, `com/example/Ledger/`, so it rewrote nothing and said nothing. A name
  whose last part starts with a capital is now that class and its nested classes; a package ends
  in `/`, `.` or `.*`, or is lower case, `com.example`, as before. A name no class that loaded
  matched is said once on stderr as the JVM ends (decision 65).
