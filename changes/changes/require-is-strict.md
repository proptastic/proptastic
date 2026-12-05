- **`require` is sure to one in a billion, and says when it can't tell.** A label failed when it
  was below what was asked at about 1 in 2,000, and passed silently if still unsure after 16 times
  the tries. It now fails only when its share is surely below nine tenths of what was asked, passes
  only when surely at or above it, and draws more tries in between, up to 64 times as many. A label
  still unsure there is incomplete: the pass says which, and how sure it got, as do its event and
  `proptastic run`'s summary, agent notes and `run-finished`. `PROPTASTIC_CERTAINTY` sets how sure,
  `1e-9` by default, and `PROPTASTIC_INCOMPLETE=fail` fails the property on an incomplete label,
  for CI. A property with `require` may make more tries than it did.
