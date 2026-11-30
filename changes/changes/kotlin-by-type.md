- **`any(…)` draws Kotlin's data classes, objects and sealed classes.** A `data class` is drawn
  through its primary constructor, component by component, as a record is; an `object` is its one
  instance; a `sealed class` or `sealed interface` is a `oneOf(…)` of its subtypes, as a Java sealed
  type is. They're read by the shape Kotlin compiles them to, so proptastic needs no Kotlin library.
  `.with(…)` overrides still name a record's components only.
