- **A map that starts empty follows a TLA+ spec.** TLC prints an empty function as `<<>>`, as it
  prints an empty sequence, so a state or a step's argument holding an empty `Map` never matched the
  spec's. A run whose map started empty failed at once: "isn't one of spec Shelf's initial states".
