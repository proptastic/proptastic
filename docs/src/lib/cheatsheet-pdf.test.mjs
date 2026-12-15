// The cheatsheet's last-page check: node --test docs/src/lib/cheatsheet-pdf.test.mjs
// It prints sheets of known length with the Chromium the build prints with.
import assert from 'node:assert/strict';
import { after, before, test } from 'node:test';
import { chromium } from 'playwright';
import { lastPageUnderHalf, pages } from './cheatsheet-pdf.mjs';

let browser;

before(async () => {
  browser = await chromium.launch();
});

after(async () => {
  await browser?.close();
});

/** Prints `tenths` tenths of an A4 page's printable height, in bands that break between pages. */
async function sheet(tenths) {
  const page = await browser.newPage();
  // A4 is 297mm, less 18mm of margins: 279mm a page, so a band is 27.9mm.
  const bands = Array.from({ length: tenths }, () => '<div style="height:27.9mm;background:#000"></div>');
  await page.setContent(`<style>body{margin:0}</style>${bands.join('')}`);
  const count = pages(
    await page.pdf({ format: 'A4', margin: { top: '9mm', bottom: '9mm', left: '9mm', right: '9mm' } }),
  );
  return { page, count };
}

test('a last page under half full is found', async () => {
  const { page, count } = await sheet(13);
  assert.equal(count, 2);
  assert.equal(await lastPageUnderHalf(page, 'A4', count), true);
});

test('a last page over half full passes', async () => {
  const { page, count } = await sheet(17);
  assert.equal(count, 2);
  assert.equal(await lastPageUnderHalf(page, 'A4', count), false);
});

test('a third page under half full is found, and one over half passes', async () => {
  const short = await sheet(23);
  assert.equal(short.count, 3);
  assert.equal(await lastPageUnderHalf(short.page, 'A4', short.count), true);
  const long = await sheet(27);
  assert.equal(long.count, 3);
  assert.equal(await lastPageUnderHalf(long.page, 'A4', long.count), false);
});

test('one page is never under half full', async () => {
  const { page, count } = await sheet(2);
  assert.equal(count, 1);
  assert.equal(await lastPageUnderHalf(page, 'A4', count), false);
});
