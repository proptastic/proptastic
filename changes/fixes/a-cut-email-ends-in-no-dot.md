- **A cut email never ends its local part in a dot.** When `emails()` drew a host long enough that
  the local part had to be cut to keep the address within 254 characters, the cut could leave a
  dot at the end, such as `abcdefghij.@…`, which is no RFC 5322 dot-atom. The cut now drops a
  trailing dot.
