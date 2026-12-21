- **A cut email never ends its local part in a dot.** `emails(hosts)` cuts a local part to leave
  room for a long host, and the cut could leave a dot at the end, such as `abcdefghij.@…`, which is
  no RFC 5322 dot-atom (decision 94). The cut now drops a trailing dot. A seed that drew such an
  email now draws it without the dot; every other email a seed draws is unchanged, and `emails()`,
  whose hosts are never long enough to cut, draws as before.
