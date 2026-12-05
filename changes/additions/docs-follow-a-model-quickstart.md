- **Getting started has a page on following a model.** "Follow a model" checks a batching counter
  against the one line it should do, `i = i + 1`, after every step; proptastic shrinks the bug to
  four increments where `get()` says 0 and the model 4, and the fix is two lines swapped. The
  Quickstart, the Overview, Stateful testing and Compare with a reference point to it, and the
  "Designs and models" guides are no longer collapsed.
