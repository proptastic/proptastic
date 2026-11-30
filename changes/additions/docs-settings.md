- **A Settings and environment page.** It lists every setting with its system property,
  environment variable, what it takes and its default, and says which wins and how to pass one
  under Gradle and Maven. It's generated from the table the library reads its settings through,
  so it can't drift from the code, and a page that names a setting that doesn't exist fails the
  build.
