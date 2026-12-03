- **The proposals file has a schema, and a CLI's early errors are valid events.**
  `contract/schemas/proposals/v1.json`, pinned in the contract, describes
  `.proptastic/proposals.yaml`: each proposal's `id`, `property`, `at`, `code`, `pin`,
  `counterexample`, `found`, `when`, `seed` and `reason`, in mutastic's shape (decision 68). The
  events schema no longer requires `edition` on a `run-failed` the CLI writes before it has chosen
  an edition, as for a mistake in the command.
