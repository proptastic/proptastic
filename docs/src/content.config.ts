import { defineCollection } from 'astro:content';
import { z } from 'astro/zod';
import { docsLoader, i18nLoader } from '@astrojs/starlight/loaders';
import { docsSchema, i18nSchema } from '@astrojs/starlight/schema';

export const collections = {
  docs: defineCollection({
    loader: docsLoader(),
    schema: docsSchema({
      // A page about one edition as a whole, such as Kotlin's, says so: `editions: [java]`, and
      // `difference:` the contract's differences that say why, as an <EditionOnly> part does
      // (scripts/check-editions.mjs, D8).
      extend: z.object({
        editions: z.array(z.string()).optional(),
        difference: z.string().optional(),
      }),
    }),
  }),
  i18n: defineCollection({ loader: i18nLoader(), schema: i18nSchema() }),
};
