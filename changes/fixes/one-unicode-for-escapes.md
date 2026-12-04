- **Escapes are the same on every JDK.** Which characters a value, a pin line or an event escapes
  followed the JDK's own Unicode data, so a character Unicode assigned after Java 17's 13.0
  printed as an escape on 17 and as itself on 25. proptastic now follows Unicode 16.0.0, as the
  contract pins it, on every JDK. It also escapes the C1 controls (U+0080 to U+009F), and an event
  escapes the same characters a value does (decision 101).
