// proptastic's docs. The pages are MDX under src/content/docs; the code they show is Java under
// ../src/docs/java, which the Gradle build compiles and runs, and DocsTest holds each page's code
// blocks and failures to what that code is and prints. So a page can't drift from proptastic.
import starlight from '@astrojs/starlight';
import { defineConfig } from 'astro/config';
import starlightLinksValidator from 'starlight-links-validator';
import starlightLlmsTxt from 'starlight-llms-txt';
import cheatsheetPdf from './src/lib/cheatsheet-pdf.mjs';
import colouredOutput from './src/lib/coloured-output.mjs';
import { css, script } from './src/lib/edition-choice.mjs';
import editionWords from './src/lib/words.mjs';
import { EDITIONS, STORED } from './src/editions.mjs';
export default defineConfig({
  // Where the site is served, for its sitemap and canonical links: docs/README.md says how
  // docs.proptastic.io is set up. DOCS_SITE serves it elsewhere, as a preview does.
  site: process.env.DOCS_SITE ?? 'https://docs.proptastic.io',
  // A failure or a pass a page shows as plain text is shown in the colours a terminal shows it in,
  // from the capture DocsTest holds to a real run (src/lib/coloured-output.mjs). A contract word in
  // shared prose is shown as the chosen edition writes it (src/lib/words.mjs).
  markdown: { remarkPlugins: [colouredOutput, editionWords] },
  integrations: [
    starlight({
      title: 'proptastic',
      // proptastic.io's own icon, as the two are one site to a reader.
      favicon: '/favicon.ico',
      // Its own 404 page is src/content/docs/404.md, in the site's words.
      disable404Route: true,
      description:
        'Property-based testing for Java, Rust, Swift, C# and F#: say what must hold for every input, and proptastic finds the input where it doesn\'t.',
      head: [
        { tag: 'link', attrs: { rel: 'icon', href: '/icon-192.png', type: 'image/png', sizes: '192x192' } },
        { tag: 'link', attrs: { rel: 'apple-touch-icon', href: '/apple-touch-icon.png' } },
        // A link from proptastic.io carries the edition its switch chose, ?edition=rust, as the
        // two sites' storage is apart: kept as the synced tabs keep it, before they're drawn.
        {
          tag: 'script',
          content: `(() => {
  const labels = ${JSON.stringify(Object.fromEntries(EDITIONS.map(({ id, label }) => [id, label])))};
  const asked = new URLSearchParams(location.search).get('edition');
  if (Object.hasOwn(labels, asked ?? '')) {
    try {
      localStorage.setItem(${JSON.stringify(STORED)}, labels[asked]);
    } catch {}
  }
})();`,
        },
        // The edition chosen, and the rules that show each edition's parts by it.
        { tag: 'style', content: css },
        { tag: 'script', content: script },
        // Umami, the same cookie-free analytics as docs.mutastic.io, as its own website: counted
        // only on docs.proptastic.io itself, never on a preview or a local build. The Privacy page,
        // src/content/docs/privacy.md, says what these two record: change it with them.
        {
          tag: 'script',
          attrs: {
            defer: true,
            src: 'https://umami.wazolabs.co/script.js',
            'data-website-id': '68c3df65-12ee-41c3-bd1a-66cda920f36b',
            'data-domains': 'docs.proptastic.io',
            // Nothing is sent from a browser that asks not to be tracked.
            'data-do-not-track': 'true',
          },
        },
        // Umami's recorder, for its replays and heatmaps, which the standard script doesn't
        // collect: a sample of sessions, the share set in Umami. It masks every form input at
        // either mask level. It reads no data-domains, but sends only once the script above has
        // a session, which it has only on docs.proptastic.io, and never under Do Not Track.
        {
          tag: 'script',
          attrs: {
            defer: true,
            src: 'https://umami.wazolabs.co/recorder.js',
            'data-website-id': '68c3df65-12ee-41c3-bd1a-66cda920f36b',
          },
        },
      ],
      components: {
        // A link back to proptastic.io beside GitHub's.
        SocialIcons: './src/components/SocialIcons.astro',
        // A link to the Privacy page under every page's footer.
        Footer: './src/components/Footer.astro',
        // The edition switch above the sidebar.
        Sidebar: './src/components/Sidebar.astro',
        // A search that opens the edition tab its result is in.
        Search: './src/components/Search.astro',
      },
      social: [{ icon: 'github', label: 'GitHub', href: 'https://github.com/proptastic/proptastic' }],
      editLink: { baseUrl: 'https://github.com/proptastic/proptastic/edit/main/docs/' },
      customCss: [
        '@fontsource-variable/bricolage-grotesque',
        '@fontsource/jetbrains-mono/400.css',
        '@fontsource/jetbrains-mono/700.css',
        './src/styles/theme.css',
      ],
      // Code in Rosé Pine, inside Starlight's frames: the options are in ec.config.mjs, where a page's
      // <Code> component (the coloured captures) can read them too.
      // Every link between pages, and to a heading on one, goes somewhere: the build fails
      // otherwise. llms.txt, llms-full.txt and llms-small.txt are the pages as text for coding
      // agents, as mutastic's site has them.
      plugins: [
        // The command line's pages are written from its declarations, and the API's from api.json,
        // not content, so the validator can't see them; the build writes each, and a link to one is
        // to a page it built.
        starlightLinksValidator({
          exclude: [
            '/reference/{run,fuzz,explain,example,corpus,environment,command-errors}/',
            '/reference/{run,fuzz,explain,example,corpus,environment,command-errors}/#*',
            '/reference/api/',
            '/reference/api/*/',
          ],
        }),
        starlightLlmsTxt(),
      ],
      sidebar: [
        {
          label: 'Getting started',
          items: [
            { label: 'Overview', link: '/' },
            'getting-started/install',
            'getting-started/quickstart',
            'getting-started/follow-a-model',
          ],
        },
        'cheatsheet',
        {
          label: 'Concepts',
          items: [
            'concepts/properties',
            'concepts/domains-and-choices',
            'concepts/how-values-are-drawn',
            'concepts/reading-a-failure',
            'concepts/shrinking',
            'concepts/which-values-mattered',
            'concepts/seeds-and-replay',
            'concepts/counterexamples',
            'concepts/test-first',
            'concepts/corpus',
            'concepts/how-sure-is-a-pass',
            'concepts/classify-and-require',
            'concepts/health-checks',
            'concepts/targeted-tries',
            'concepts/every-value',
            'concepts/profiles-and-budgets',
            'concepts/fuzzing',
            'concepts/how-a-run-works',
          ],
        },
        {
          label: 'Patterns',
          items: [
            { label: 'All patterns', link: '/patterns/' },
            'patterns/round-trip',
            'patterns/idempotence',
            'patterns/invariant',
            'patterns/commutativity',
            'patterns/conservation',
            'patterns/compare-with-a-reference',
            'patterns/metamorphic',
            'patterns/laws',
          ],
        },
        {
          label: 'Guides',
          items: [
            {
              label: 'Writing properties',
              collapsed: true,
              items: [
                'guides/domains',
                'guides/recursive',
                'guides/dates',
                'guides/language-types',
                'guides/formats',
                'guides/a-bank-account',
                'guides/from-example-tests',
                'guides/when-a-write-fails',
                'guides/testing-a-fake',
              ],
            },
            {
              label: 'Test first',
              collapsed: true,
              items: [
                'guides/test-first',
                'guides/test-first-agent',
                'guides/test-first-refactor',
              ],
            },
            {
              label: 'Steps and threads',
              collapsed: true,
              items: [
                'guides/stateful-testing',
                'guides/concurrency',
                'guides/races-in-plain-code',
                'guides/async',
              ],
            },
            {
              label: 'Designs and models',
              items: [
                'guides/counter-in-tla',
                'guides/counter-in-lean',
                'guides/follow-a-model',
                'guides/from-design-to-code',
                'guides/from-code-to-design',
                'guides/finding-a-deadlock',
              ],
            },
            {
              label: 'Frameworks, Kotlin and Unity',
              collapsed: true,
              items: ['guides/test-frameworks', 'guides/kotlin', 'guides/unity'],
            },
            {
              label: 'The command line',
              collapsed: true,
              items: [
                'guides/build-plugins',
                'guides/keeping-an-example',
                'guides/searching-longer',
                'guides/faster-runs',
                'guides/corpus',
              ],
            },
            {
              label: 'CI',
              collapsed: true,
              items: ['guides/ci', 'guides/fuzzing-in-ci', 'guides/with-mutastic'],
            },
          ],
        },
        {
          label: 'Reference',
          items: [
            'reference/settings',
            'reference/errors',
            'reference/failure-output',
            'reference/files',
            'reference/schemas',
            'reference/vocabulary',
            'reference/domains',
            'reference/internet',
            'reference/agent',
            { label: 'API', link: '/reference/api/' },
            'reference/compatibility',
          ],
        },
        {
          label: 'Command line',
          items: [
            { label: 'proptastic run', link: '/reference/run/' },
            { label: 'proptastic fuzz', link: '/reference/fuzz/' },
            { label: 'proptastic explain', link: '/reference/explain/' },
            { label: 'proptastic example', link: '/reference/example/' },
            { label: 'proptastic corpus', link: '/reference/corpus/' },
            { label: 'Environment and exit codes', link: '/reference/environment/' },
            { label: 'Command errors', link: '/reference/command-errors/' },
          ],
        },
        {
          label: 'Coding agents',
          items: [
            { label: 'Overview', link: '/agents/' },
            'agents/claude-code',
            'agents/other-agents',
          ],
        },
        {
          label: 'Help',
          items: ['help/troubleshooting', 'help/faq', 'help/glossary'],
        },
        'editions',
        'further-reading',
      ],
    }),
    // The cheatsheet as a PDF, printed from the built page by headless Chromium, so it's always
    // the page as served (src/lib/cheatsheet-pdf.mjs).
    cheatsheetPdf(),
  ],
});
