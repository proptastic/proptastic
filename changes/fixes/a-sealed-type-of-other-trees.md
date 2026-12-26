- **`any(…)` draws a sealed type whose subtypes hold another type's tree.** Where each record it
  permits held a type that holds itself, such as a `Tree` with a `List<Tree>`, it was refused with
  `permits no subtype that ends a draw`, though none of them holds the sealed type again.
