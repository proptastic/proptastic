// The cheatsheet as a PDF, printed from the page the build just wrote, so it can never say other
// than the page does. Once the site is built, the built site is served on a local port, and
// Playwright's headless Chromium, pinned in package.json, prints /cheatsheet/ with its print
// stylesheet (src/styles/cheatsheet-print.css), once on A4 and once on US Letter, into
// dist/cheatsheet/. Links in it point at the site's own address, not the local one, and nothing
// is fetched from elsewhere while it prints.
//
// It needs Chromium where the site is built: `npx playwright install --only-shell chromium` in
// docs/ (`just setup` runs it). Without it the build fails and says so, rather than serve a page
// whose Download PDF button goes nowhere.
import { createReadStream, existsSync, statSync } from 'node:fs';
import { writeFile } from 'node:fs/promises';
import { createServer } from 'node:http';
import { extname, join, normalize, sep } from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium } from 'playwright';

/** The page printed, and the files it's printed into, beside it, by paper size. */
const PAGE = '/cheatsheet/';
export const PAPERS = {
  A4: 'cheatsheet/proptastic-cheatsheet-a4.pdf',
  Letter: 'cheatsheet/proptastic-cheatsheet-letter.pdf',
};

/**
 * The most pages the sheet may print on, on either paper: past it the build fails. Three, since
 * the advanced domains joined it: two held everything else at its type sizes, but not them too.
 */
const MOST_PAGES = 3;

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
function pages(pdf) {
  return pdf.toString('latin1').match(/\/Type\s*\/Page(?![s\w])/g)?.length ?? 0;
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
    const page = await browser.newPage({ colorScheme: 'light' });
    // The built site alone: the analytics, and anything else from elsewhere, aren't loaded.
    await page.route('**/*', (route) =>
      route.request().url().startsWith(local) ? route.continue() : route.abort(),
    );
    await page.goto(local + PAGE, { waitUntil: 'networkidle' });
    await page.emulateMedia({ media: 'print', colorScheme: 'light' });
    await page.evaluate(() => document.fonts.ready);
    // A link on the sheet goes to the site, not to the port it was printed from.
    await page.evaluate((base) => {
      for (const link of document.querySelectorAll('a[href]')) {
        link.href = new URL(link.getAttribute('href'), base + location.pathname).href;
      }
    }, site.replace(/\/$/, ''));
    for (const [format, file] of Object.entries(PAPERS)) {
      const pdf = await page.pdf({
        format,
        printBackground: true,
        margin: { top: '9mm', bottom: '9mm', left: '9mm', right: '9mm' },
        outline: true,
        tagged: true,
      });
      const count = pages(pdf);
      await writeFile(join(root, file), pdf);
      if (count > MOST_PAGES) {
        throw new Error(
          `the cheatsheet prints on ${count} pages of ${format}, more than ${MOST_PAGES}: ` +
            `make it shorter, or its print stylesheet tighter (${file})`,
        );
      }
      logger.info(`${file}: ${count} pages of ${format}`);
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
