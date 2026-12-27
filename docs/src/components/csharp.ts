// The C# edition's snippets and captures, as proptastic-dotnet's docs project exports them
// (docs/csharp.json there), copied at the commit src/data/csharp/pin.json names
// (scripts/pin-csharp.sh). proptastic-dotnet's tests compile and run every snippet, and hold every
// capture to what `dotnet test` printed; docs.CSharpEditionTest holds the copy to the pin and each
// name a page uses to the copy.
// `coloured` is each capture's run in colour, where it printed colour, held there to the plain
// capture: with its escape codes taken out, it's the capture.
import csharp from '../data/csharp/csharp.json';
import { stripped } from '../lib/coloured-output.mjs';

const { snippets, outputs, coloured = {} } = csharp as {
  snippets: Record<string, string>;
  outputs: Record<string, string>;
  coloured?: Record<string, string>;
};

/**
 * The docs project's own marks on a test, which a reader's project hasn't got: one that's meant to
 * fail runs only while its output is being recorded, and one that needs TLC only where it is.
 */
const MARKS = /[,;] (?:FailsOnPurpose\("[^"]*"\)|NeedsTlc)(?=[\],;>])|^ *\[<?(?:FailsOnPurpose\("[^"]*"\)|NeedsTlc)>?\]\n/gm;

/** The snippets named, `a, b`, joined by a blank line, as a page shows them. */
export function snippet(names: string): string {
  return names
    .split(/,\s*/)
    .map((name) => {
      const found = snippets[name];
      if (found === undefined) {
        throw new Error(`the pinned C# docs have no snippet ${name}: scripts/pin-csharp.sh`);
      }
      return found;
    })
    .join('\n')
    .replace(MARKS, '')
    .replace(/\n$/, '');
}

/** The capture named, `quickstart/first`: what that property printed. */
export function output(name: string): string {
  const found = outputs[name];
  if (found === undefined) {
    throw new Error(`the pinned C# docs have no capture ${name}: scripts/pin-csharp.sh`);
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
    throw new Error(`the pinned C# docs' coloured ${name} isn't its capture: scripts/pin-csharp.sh`);
  }
  return text;
}
