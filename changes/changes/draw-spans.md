- **Shrinking works on whole elements, records and steps.** Each draw now records where it starts
  and ends in the choice sequence, nested as the draws were, and the shrinker uses those spans: it
  deletes or zeroes a whole value longer than 8 choices, and merges a step into another of its kind
  however many choices sit between the step's flag and its amount. A record step's deposits of 60
  and 40 used to stay apart because the pick of a sealed type's subtype sat between them; the
  bank guide's failure now shrinks to three steps, not four. Spans are worked out again on every
  replay, so no saved counterexample, id or corpus entry changes (decision 108).
