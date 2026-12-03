import type { APIRoute } from 'astro';
import { SCHEMAS, schemaText, type SchemaName } from '../../../components/schemas';

// Each schema as the contract has it, at /schemas/<name>/v1.json, for a tool to fetch.

export function getStaticPaths() {
  return SCHEMAS.map((name) => ({ params: { name } }));
}

export const GET: APIRoute = ({ params }) =>
  new Response(schemaText(params.name as SchemaName), {
    headers: { 'Content-Type': 'application/schema+json' },
  });
