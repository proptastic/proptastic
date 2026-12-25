// The cheatsheet as a PDF, printed from the page the build just wrote, so it can never say other
// than the page does. Once the site is built, the built site is served on a local port, and
// Playwright's headless Chromium, pinned in package.json, prints /cheatsheet/ with its print
// stylesheet (src/styles/cheatsheet-print.css), for each edition, chosen as a link from
// proptastic.io chooses it (?edition=rust), once on A4 and once on US Letter, into dist/cheatsheet/
// (src/lib/cheatsheet-files.mjs names the files). Links in it point at the site's own address, not the local one, and nothing
// is fetched from elsewhere while it prints.
//
// Each PDF must also end on a page at least half full (lastPageUnderHalf): three pages, the last
// nearly blank, is a sheet to shorten or fill, not to print.
//
// It needs Chromium where the site is built: `npx playwright install --only-shell chromium` in
// docs/ (`just setup` runs it). Without it the build fails and says so, rather than serve a page
// whose Download PDF button goes nowhere.
import { createReadStream, existsSync, readFileSync, statSync } from 'node:fs';
import { writeFile } from 'node:fs/promises';
import { createServer } from 'node:http';
import { extname, join, normalize, sep } from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium } from 'playwright';
import { EDITIONS } from '../editions.mjs';
import { pdfs, sheetEditions } from './cheatsheet-files.mjs';

/** The page printed. */
const PAGE = '/cheatsheet/';

/** The most pages the sheet may print on, on either paper: past it the build fails (Brian, 15 Dec
 * 2026: three, so long as no page is left mostly blank). */
const MOST_PAGES = 3;

/** Each paper's size in millimetres, as Chromium prints `format`. */
const PAPERS = {
  A4: { width: 210, height: 297 },
  Letter: { width: 215.9, height: 279.4 },
};

/** The margins every PDF is printed with. */
const MARGIN = { top: '9mm', bottom: '9mm', left: '9mm', right: '9mm' };

/**
 * Whether the last of `count` pages that `page` prints on `format` is under half full. It prints
 * again at the same width on pages taller by half a page shared among the other `count - 1`: if
 * the sheet then fits on `count - 1` pages, the last page held less than half a page.
 */
export async function lastPageUnderHalf(page, format, count) {
  if (count < 2) return false;
  const { width, height } = PAPERS[format];
  const taller = (height * (count - 1 + 0.5)) / (count - 1);
  const pdf = await page.pdf({
    width: `${width}mm`,
    height: `${taller}mm`,
    printBackground: true,
    margin: MARGIN,
  });
  return pages(pdf) <= count - 1;
}

const TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.css': 'text/css',
  '.js': 'text/javascript',
  '.mjs': 'text/javascript',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.woff': 'font/woff',
  '.woff2': 'font/woff2',
  '.json': 'application/json',
};

/** Serves `root`, the built site, on a free local port, as the site would be served. */
function serve(root) {
  const server = createServer((request, response) => {
    const path = normalize(decodeURIComponent(new URL(request.url, 'http://x').pathname));
    let file = join(root, path);
    if (!file.startsWith(root + sep) && file !== root) {
      response.writeHead(403).end();
      return;
    }
    if (existsSync(file) && statSync(file).isDirectory()) {
      file = join(file, 'index.html');
    }
    if (!existsSync(file)) {
      response.writeHead(404).end();
      return;
    }
    response.writeHead(200, { 'content-type': TYPES[extname(file)] ?? 'application/octet-stream' });
    createReadStream(file).pipe(response);
  });
  return new Promise((resolve) => server.listen(0, '127.0.0.1', () => resolve(server)));
}

/** The number of pages in `pdf`, a PDF's bytes: its page objects, which Chromium writes plainly. */
export function pages(pdf) {
  return pdf.toString('latin1').match(/\/Type\s*\/Page(?![s\w])/g)?.length ?? 0;
}

/** Prints `edition`'s sheet, from the site served at `local`, into its PDFs under `root`. */
async function print(browser, local, site, edition, root, logger) {
  const page = await browser.newPage({ colorScheme: 'light' });
  // The built site alone: the analytics, and anything else from elsewhere, aren't loaded.
  await page.route('**/*', (route) =>
    route.request().url().startsWith(local) ? route.continue() : route.abort(),
  );
  await page.goto(`${local}${PAGE}?edition=${edition}`, { waitUntil: 'networkidle' });
  await page.emulateMedia({ media: 'print', colorScheme: 'light' });
  await page.evaluate(() => document.fonts.ready);
  // Every edition's tab on it shows the edition, so the sheet is that edition's alone. Tabs
  // inside an edition's side, as C#'s and F#'s (DotnetTabs), are that edition's own.
  const label = EDITIONS.find(({ id }) => id === edition).label;
  const shown = await page.evaluate(() =>
    [
      ...document.querySelectorAll(
        'starlight-tabs[data-sync-key="edition"] > .tablist-wrapper [role="tab"][aria-selected="true"]',
      ),
    ].map(
      (tab) => tab.textContent.trim(),
    ),
  );
  const other = shown.find((tab) => tab !== label);
  if (shown.length === 0 || other !== undefined) {
    throw new Error(`the ${edition} cheatsheet shows a ${other ?? 'missing'} tab`);
  }
  // A link on the sheet goes to the site, not to the port it was printed from.
  await page.evaluate((base) => {
    for (const link of document.querySelectorAll('a[href]')) {
      link.href = new URL(link.getAttribute('href'), base + location.pathname).href;
    }
  }, site.replace(/\/$/, ''));
  for (const [format, file] of Object.entries(pdfs(edition))) {
    const pdf = await page.pdf({
      format,
      printBackground: true,
      margin: MARGIN,
      outline: true,
      tagged: true,
    });
    const count = pages(pdf);
    await writeFile(join(root, file), pdf);
    if (count > MOST_PAGES) {
      throw new Error(
        `the ${edition} cheatsheet prints on ${count} pages of ${format}, more than ${MOST_PAGES}: ` +
          `make it shorter, or its print stylesheet tighter (${file})`,
      );
    }
    if (await lastPageUnderHalf(page, format, count)) {
      throw new Error(
        `the ${edition} cheatsheet's last page of ${format} is under half full, of ${count}: ` +
          `make it shorter or fill the page (${file})`,
      );
    }
    logger.info(`${file}: ${count} pages of ${format}, the last at least half full`);
  }
  await page.close();
}

/** Prints the built site's cheatsheet into its PDFs; `site` is the address links point at. */
export async function printCheatsheet(dist, site, logger) {
  const root = fileURLToPath(dist).replace(/[\\/]$/, '');
  const server = await serve(root);
  const local = `http://127.0.0.1:${server.address().port}`;
  let browser;
  try {
    try {
      browser = await chromium.launch();
    } catch (error) {
      throw new Error(
        "the cheatsheet's PDF needs Chromium: `npx playwright install --only-shell chromium` in " +
          `docs/, or \`just setup\`\n${error.message}`,
      );
    }
    // Only the editions the page has something of its own for: one whose every side is still
    // coming has no sheet (cheatsheet-files.mjs).
    const page = readFileSync(new URL('../content/docs/cheatsheet.mdx', import.meta.url), 'utf8');
    for (const id of sheetEditions(page, EDITIONS)) {
      await print(browser, local, site, id, root, logger);
    }
  } finally {
    await browser?.close();
    server.close();
  }
}

/** The Astro integration: prints the cheatsheet once the site is built. */
export default function cheatsheetPdf() {
  let site;
  return {
    name: 'cheatsheet-pdf',
    hooks: {
      'astro:config:done': ({ config }) => {
        site = config.site ?? 'https://docs.proptastic.io';
      },
      'astro:build:done': async ({ dir, logger }) => {
        await printCheatsheet(dir, site, logger);
      },
    },
  };
}
