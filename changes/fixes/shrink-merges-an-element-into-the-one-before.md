- **A list whose failing element follows a long first one shrinks to that element.** When the first
  element has no flag of its own, as a path's first name hasn't, deleting it alone or lowering it
  can leave a shortest failing list out of reach. Once its other passes are stuck, the shrinker now
  deletes an element's value with the flag that starts the next, the elements after it moving up
  (decision 166).
