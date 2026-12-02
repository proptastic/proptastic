- **The contract pins a model's JSON.** Decision 33 now says how every edition writes the values
  it sends a model and the answers it compares: whole numbers exact to 64 bits, a sum type's
  variant untagged, an optional value or `null`, map keys as strings. It's what Java writes today,
  so two editions following one model send the same lines; `FollowsTest` holds each.
