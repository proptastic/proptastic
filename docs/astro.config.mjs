// proptastic's docs. The pages are MDX under src/content/docs; the code they show is Java under
// ../src/docs/java, which the Gradle build compiles and runs, and DocsTest holds each page's code
// blocks and failures to what that code is and prints. So a page can't drift from proptastic.
import starlight from '@astrojs/starlight';
import { defineConfig } from 'astro/config';
import starlightLinksValidator from 'starlight-links-validator';
// TLA+, PlusCal and TLC configs, which Shiki doesn't know: vscode-tlaplus's grammars (MIT), named
// for the fences the pages use. The TLA+ and PlusCal grammars include each other, so both load.
import tlaplus from './src/grammars/tlaplus-grammar.json' with { type: 'json' };
import pluscal from './src/grammars/pluscal-grammar.json' with { type: 'json' };
import tlcConfig from './src/grammars/cfg-grammar.json' with { type: 'json' };

// The TLA+ grammar matches only inside a `---- MODULE … ----` block, and a page shows parts of a
// module, so its top level takes the patterns a module's body has (which still match a module).
const grammars = [
  { ...tlaplus, name: 'tla', aliases: ['tlaplus'], patterns: tlaplus.repository.module.patterns },
  { ...pluscal, name: 'pluscal' },
  { ...tlcConfig, name: 'tlc-cfg' },
];

export default defineConfig({
  // Where the site is served, for its sitemap and canonical links. There's no domain yet: until
  // one is settled, the site says it's where `npm run preview` serves it, and a deploy sets
  // DOCS_SITE.
  site: process.env.DOCS_SITE ?? 'http://localhost:4321',
  integrations: [
    starlight({
      title: 'proptastic',
      // Its own 404 page is src/content/docs/404.md, in the site's words.
      disable404Route: true,
      description:
        'Property-based testing for Java: say what must hold for every input, and proptastic finds the input where it doesn\'t.',
      social: [{ icon: 'github', label: 'GitHub', href: 'https://github.com/proptastic/proptastic' }],
      editLink: { baseUrl: 'https://github.com/proptastic/proptastic/edit/main/docs/' },
      customCss: [
        '@fontsource-variable/bricolage-grotesque',
        '@fontsource/jetbrains-mono/400.css',
        '@fontsource/jetbrains-mono/700.css',
        './src/styles/theme.css',
      ],
      // Code in Rosé Pine, whose rose and gold sit with the pomegranate, inside Starlight's frames
      // (so their grounds and borders are the site's warm greys). A marked line or span takes a
      // faint seed pink, edged in the accent; an inserted line the leaf's sage and a deleted one
      // the danger aside's vermilion, so a deletion doesn't read as a mark. Expressive Code lifts
      // any token below 5.5:1 on its ground.
      expressiveCode: {
        themes: ['rose-pine', 'rose-pine-dawn'],
        useStarlightUiThemeColors: true,
        // What a run printed is shown as it was printed, so a long line wraps rather than scroll.
        // Code doesn't wrap: DocsTest holds every snippet to 80 columns, which the column fits.
        defaultProps: { overridesByLang: { text: { wrap: true } } },
        shiki: { langs: grammars },
        styleOverrides: { textMarkers: { insHue: '120', delHue: '50' } },
        customizeTheme: (theme) => {
          theme.styleOverrides.textMarkers = {
            ...theme.styleOverrides.textMarkers,
            markBackground: 'color-mix(in srgb, var(--sl-color-accent-low), transparent 40%)',
            markBorderColor: 'var(--sl-color-accent)',
          };
          return theme;
        },
      },
      // Every link between pages, and to a heading on one, goes somewhere: the build fails
      // otherwise.
      plugins: [starlightLinksValidator()],
      sidebar: [
        {
          label: 'Getting started',
          items: [{ label: 'Overview', link: '/' }, 'install', 'quickstart'],
        },
        {
          label: 'Writing properties',
          items: ['domains'],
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
          ],
        },
        {
          label: 'How it works',
          items: ['how-values-are-drawn', 'seeds-and-replay', 'shrinking'],
        },
        {
          label: 'Guides',
          items: [
            'a-bank-account',
            'stateful-testing',
            'follow-a-model',
            'from-design-to-code',
            'from-code-to-design',
            'finding-a-deadlock',
            'with-your-test-framework',
          ],
        },
        {
          label: 'Reference',
          items: ['reference/settings'],
        },
        'further-reading',
      ],
    }),
  ],
});
