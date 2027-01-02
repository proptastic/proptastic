// The editions the docs show a tab for, the home edition first: its side is the page as it always
// was. A new edition is a row here; EditionTabs then gives every tabbed part a tab for it, and
// scripts/check-editions.mjs fails the build on each part whose side for it isn't written, or
// marked as coming with <Coming edition="…" slice="…" />. An edition not released yet names the
// release it first comes in, `first`, which its coming parts say where the contract plans none.
//
// `of` names the edition a language is written by: F# is C#'s, with one contract, repository and
// release between them, and a tab of its own (src/lib/dotnet-sides.mjs).
//
// `tools` are the names of the edition's own toolchain, its builds, test runners and runtime:
// shared prose, which every reader sees, names none of one edition's without the others', so a
// sentence about Gradle goes in Java's side of the tabs (scripts/check-editions.mjs, D8).
export const EDITIONS = [
  {
    id: 'java',
    label: 'Java',
    tools: ['Gradle', 'gradle', 'gradlew', 'Maven', 'mvn', 'mvnw', 'Surefire', 'Failsafe', 'JUnit', 'TestNG', 'Kotest', 'Spock', 'JVM', 'JDK', 'javac', 'Javadoc', 'javadoc'],
  },
  {
    id: 'rust',
    label: 'Rust',
    tools: ['cargo', 'Cargo', 'nextest', 'rustc', 'rustup', 'rustdoc', 'libtest', 'crates.io', 'docs.rs', 'Clippy', 'clippy'],
  },
  {
    id: 'swift',
    label: 'Swift',
    tools: ['SwiftPM', 'swift test', 'swift build', 'Xcode', 'xcodebuild', 'xcrun', 'XCTest', 'Swift Testing', 'Package.swift', 'DocC'],
  },
  {
    id: 'csharp',
    label: 'C#',
    first: '1.4.0',
    tools: ['dotnet test', 'dotnet build', 'MSBuild', 'NuGet', 'xUnit', 'NUnit', 'MSTest', 'VSTest', '.csproj', 'DocFX'],
  },
  {
    id: 'fsharp',
    label: 'F#',
    of: 'csharp',
    first: '1.4.0',
    tools: ['dotnet test', 'dotnet build', 'MSBuild', 'NuGet', 'xUnit', 'NUnit', 'MSTest', 'VSTest', '.csproj', 'DocFX'],
  },
];

/** The contract's id for an edition: C#'s for F#, which it writes (`of`). */
export const contractId = (id) => EDITIONS.find((edition) => edition.id === id)?.of ?? id;

/**
 * The languages `id` writes that have a part of their own among `shown`, space-separated: what a
 * part of `id`'s beside theirs is `except` for, so a reader of F# sees F#'s and not C#'s as well.
 */
export const besides = (id, shown) =>
  EDITIONS.filter((edition) => edition.of === id && shown.includes(edition.id)).map((edition) => edition.id).join(' ') || undefined;

/** The home edition's id. */
export const HOME = EDITIONS[0].id;

/**
 * The kept editions' next release, the one `scripts/check-editions.mjs --release` checks: a coming
 * part whose slice the contract defers past it doesn't stop it. A coming part never says it: its
 * release is the contract's, the marker's or the edition's first, or none.
 */
export const NEXT = '1.5.0';

/** The browser's stored choice, shared with proptastic.io: Starlight's own key for the synced tabs. */
export const STORED = 'starlight-synced-tabs__edition';
