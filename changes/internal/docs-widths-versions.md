- **The docs hold their widths and their version.** mutastic's width check, ported, fails a
  hand-written block line over 80 columns and lists output; the version a page shows comes from the
  build through `versions.ts`, and `VersionsTest` fails a page that types its own, or a sample or
  the README whose version isn't the build's.
