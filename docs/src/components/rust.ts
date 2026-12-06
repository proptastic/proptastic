// The Rust edition's snippets and captures, as proptastic-rs's docs crate exports them
// (docs/rust.json there), copied at the commit src/data/rust/pin.json names (scripts/pin-rust.sh).
// proptastic-rs's tests compile and run every snippet and hold every capture to what it printed,
// and docs.RustEditionTest holds the copy to the pin and each name a page uses to the copy.
import rust from '../data/rust/rust.json';

const { snippets, outputs } = rust as {
  snippets: Record<string, string>;
  outputs: Record<string, string>;
};

/** The snippets named, `a, b`, joined by a blank line, as a page shows them. */
export function snippet(names: string): string {
  return names
    .split(/,\s*/)
    .map((name) => {
      const found = snippets[name];
      if (found === undefined) {
        throw new Error(`the pinned Rust docs have no snippet ${name}: scripts/pin-rust.sh`);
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
    throw new Error(`the pinned Rust docs have no capture ${name}: scripts/pin-rust.sh`);
  }
  return found.replace(/\n$/, '');
}
