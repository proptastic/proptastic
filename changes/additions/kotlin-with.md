- **In Kotlin, `.with(Line::quantity, d)` names a data class's property.** `any(…)` drew a data
  class, but `.with(…)` named only a record's accessor, as a Kotlin property reference reaches Java
  as a lambda that hides its name. A new jar, `io.proptastic:proptastic-kotlin`, has the extension,
  taking Kotlin's own `KProperty1`, so a renamed property breaks at compile time; the library's jar
  still needs no Kotlin. `just install` installs both (decision 44).
