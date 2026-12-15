// The Swift edition's snippets and captures, as proptastic-swift's docs package exports them
// (docs/swift.json there), copied at the commit src/data/swift/pin.json names (scripts/pin-swift.sh).
// proptastic-swift's tests compile and run every snippet, on Linux and on a Mac, and hold every
// capture to what it printed; docs.SwiftEditionTest holds the copy to the pin and each name a page
// uses to the copy.
// `coloured` is each capture's run with PROPTASTIC_COLOR=always, where it printed colour, held
// there to the plain capture: with its escape codes taken out, it's the capture.
import swift from '../data/swift/swift.json';
import { stripped } from '../lib/coloured-output.mjs';

const { snippets, outputs, coloured = {} } = swift as {
  snippets: Record<string, string>;
  outputs: Record<string, string>;
  coloured?: Record<string, string>;
};

/** The snippets named, `a, b`, joined by a blank line, as a page shows them. */
export function snippet(names: string): string {
  return names
    .split(/,\s*/)
    .map((name) => {
      const found = snippets[name];
      if (found === undefined) {
        throw new Error(`the pinned Swift docs have no snippet ${name}: scripts/pin-swift.sh`);
      }
      return found;
    })
    .join('\n')
    .replace(/\n$/, '');
}

/** The capture named, `quickstart/first`: what that property printed. */
export function output(name: string): string {
  const found = outputs[name];
  if (found === undefined) {
    throw new Error(`the pinned Swift docs have no capture ${name}: scripts/pin-swift.sh`);
  }
  return found.replace(/\n$/, '');
}

/**
 * The capture named in a terminal's colours, its escape codes and all, or undefined where it
 * printed none: a page shows it in the plain capture's place, as Expressive Code's `ansi`.
 */
export function colouredOutput(name: string): string | undefined {
  const found = coloured[name];
  if (found === undefined) {
    return undefined;
  }
  const text = found.replace(/\n$/, '');
  if (stripped(text) !== output(name)) {
    throw new Error(`the pinned Swift docs' coloured ${name} isn't its capture: scripts/pin-swift.sh`);
  }
  return text;
}
