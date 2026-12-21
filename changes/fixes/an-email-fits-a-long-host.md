- **An email at a long host stays within 254 characters.** `emails(hosts)` kept one character of
  local part however long the host, so at a host of 253 characters, which `domains(topLevel)` and a
  test's own hosts can give, it drew an email of 255. Such a host now loses its leading labels, as
  `domains(topLevel)` drops them, until one local character fits (decision 94, amended). It draws
  nothing more: a seed draws the same choices, and only an email at such a host is drawn
  differently, at a shorter host under the same domain.
