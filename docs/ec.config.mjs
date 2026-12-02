// Expressive Code's options, for the pages' code blocks and for the <Code> component, which reads
// them from this file: it can't from astro.config.mjs, as a function there isn't JSON.
import { defineEcConfig } from '@astrojs/starlight/expressive-code';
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

// Code in Rosé Pine, whose rose and gold sit with the pomegranate, inside Starlight's frames (so
// their grounds and borders are the site's warm greys). A marked line or span takes a faint seed
// pink, edged in the accent; an inserted line the leaf's sage and a deleted one the danger aside's
// vermilion, so a deletion doesn't read as a mark. Expressive Code lifts any token below 5.5:1 on
// its ground.
export default defineEcConfig({
  themes: ['rose-pine', 'rose-pine-dawn'],
  useStarlightUiThemeColors: true,
  // What a run printed is shown as it was printed, so a long line wraps rather than scroll, in
  // colour (`ansi`, its escape codes rendered) or not. Code doesn't wrap: DocsTest holds every
  // snippet to 80 columns, which the column fits.
  defaultProps: { overridesByLang: { 'text,ansi': { wrap: true } } },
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
});
