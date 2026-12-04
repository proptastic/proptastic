- **Serials and UUIDs shrink to their anchor, whatever the seed.** About one failure in thirty
  from `inSerials(…)` shrank to an edge, Excel 1904's 0.0 or Excel 1900's 60.0, and about one in
  four from `uuids()` to the nil UUID, as an edge took fewer choices than the anchor. Each now
  draws its value first and its edge after, so an edge's choices are never fewer. What a seed
  draws from `inSerials(…)` and `uuids()` changes, so a printed rerun line from before may
  draw another value.
