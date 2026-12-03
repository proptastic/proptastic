- **The contract pins a model's JSON.** Decision 33 now says how every edition writes the values
  it sends a model and the answers it compares: whole numbers exact at any size, a sum type's
  variant tagged, a set compared as a set, an optional value or `null`, map keys as strings, and
  each edition's types in its `modelJson` binding. Two editions following one model send the same
  values; `FollowsTest` holds each.
