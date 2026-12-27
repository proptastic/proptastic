import { readFileSync } from 'node:fs';
import { join } from 'node:path';

// The JSON Schemas proptastic's files follow, read from the contract, where every edition's tests
// hold them. The site serves them at /schemas/<name>/v1.json and renders their fields from them,
// so neither can drift from what the editions check.

/** The schemas, by the name their folder in contract/schemas has. */
export const SCHEMAS = ['events', 'explain', 'manifest', 'proposals', 'report'] as const;

export type SchemaName = (typeof SCHEMAS)[number];

/** contract/schemas/<name>/v1.json as text; the site builds in docs/, one folder below it. */
export function schemaText(name: SchemaName): string {
  return readFileSync(join(process.cwd(), '..', 'contract', 'schemas', name, 'v1.json'), 'utf8');
}

/** contract/schemas/<name>/v1.json, read. */
export function schema(name: SchemaName): Schema {
  return JSON.parse(schemaText(name));
}

/** The parts of a JSON Schema the pages read. */
export interface Schema {
  title?: string;
  description?: string;
  type?: string | string[];
  const?: unknown;
  enum?: unknown[];
  $ref?: string;
  items?: Schema;
  oneOf?: Schema[];
  /** What an object's other fields hold, as a count by each label. */
  additionalProperties?: Schema | boolean;
  required?: string[];
  properties?: Record<string, Schema>;
  $defs?: Record<string, Schema>;
}
