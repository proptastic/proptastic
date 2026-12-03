- **The events and the manifest have JSON Schemas.** `contract/schemas/events/v1.json` describes
  `proptastic.events/v1`, a property's `property-passed` and `property-failed` and the CLI's
  `run-failed`; `contract/schemas/manifest/v1.json` describes `properties.json`. The contract pins
  each by its SHA-256, so the CLI and mutastic can keep a copy and check it, and `SchemasTest`
  holds every event and manifest the library writes to them, read strictly.
