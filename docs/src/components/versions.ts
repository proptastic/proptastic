import { readFileSync } from 'node:fs';
import { join } from 'node:path';

// The version these docs tell people to install, read from the build, so no page types it and a
// release can't ship docs that install the one before it. DocsTest fails a page that types a
// version beside proptastic's coordinates where the build doesn't hold it.

// The site builds in docs/, so the build is one folder up; import.meta.url is the bundle's, not this
// file's, once Astro has built it.
const build = readFileSync(join(process.cwd(), '..', 'build.gradle.kts'), 'utf8');
const declared = build.match(/^version = "(?<version>[^"]+)"$/m)?.groups?.version;
if (!declared) {
  throw new Error('build.gradle.kts declares no version = "…"');
}

/** The release these docs describe, `0.1.0`: the library's version as the build declares it. */
export const release: string = declared;
