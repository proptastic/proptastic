// proptastic's docs. The pages are MDX under src/content/docs; the code they show is Java under
// ../src/docs/java, which the Gradle build compiles and runs, and DocsTest holds each page's code
// blocks and failures to what that code is and prints. So a page can't drift from proptastic.
import starlight from '@astrojs/starlight';
import { defineConfig } from 'astro/config';
import starlightLinksValidator from 'starlight-links-validator';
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
      // Code in Rosé Pine, inside Starlight's frames: the options are in ec.config.mjs, where a page's
      // <Code> component (the coloured captures) can read them too.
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
            'concurrency',
            'races-in-plain-code',
            'follow-a-model',
            'from-design-to-code',
            'from-code-to-design',
            'finding-a-deadlock',
            'how-sure-is-a-pass',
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
