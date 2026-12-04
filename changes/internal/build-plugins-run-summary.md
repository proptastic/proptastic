- **The build plugins' run summary, formats and reports.** `proptastic-commands` writes what
  `proptastic run` prints, in each format, and proptastic's own reports, `report.json`,
  `index.html` and `report.sarif`, from the files a run leaves, as proptastic-rs's CLI writes them:
  the CLI's own captures in its docs print the same, byte for byte. Each command it offers is
  written the build's way, a Gradle task or a Maven goal, or the CLI's (decision 102).
