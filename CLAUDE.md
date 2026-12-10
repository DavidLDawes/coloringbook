# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

This is an Android coloring book application that allows users to color SVG vector images. The app demonstrates SVG usage in Android and includes custom touch-based color selection and painting functionality.

## Key Dependencies and Libraries

- **PhotoView**: Custom fork from `https://github.com/chrisbanes/PhotoView` (in `photoview/` module)
- **Sharp library**: SVG parsing and drawing, `com.pixplicity.sharp:sharp` from Maven Central (its pom has a broken
  "unspecified" dependency, so it is declared with `transitive = false`)
- **Android SDK**: Target/Compile SDK 36, Min SDK 26
- **Java**: Source and target are Java 17. Gradle runs its daemon on JDK 21 (`gradle/gradle-daemon-jvm.properties`) and downloads that JDK itself if it is missing; launching the wrapper needs JDK 17 or newer

## Build Commands

**Important**: Launching Gradle needs JDK 17 or newer (Java 11 fails). Gradle provisions the JDK 21 daemon on its own. The repo has no `gradlew.bat`, so run the wrapper from Git Bash (`./gradlew`) or use Android Studio.

- **Build**: `./gradlew build`
- **Assemble**: `./gradlew assemble`
- **Tests**: `./gradlew test` and `./gradlew connectedAndroidTest`
- **Lint**: `./gradlew lint` (no baseline: fix new warnings)
- **Clean**: `./gradlew clean`

## Architecture

### Module Structure
- **app/**: Main Android application module
  - `MainActivity.java`: the color strips, menu actions and dialogs (help, about, zoom, grays, pickers)
  - `PictureView.java`: the coloring canvas (SVG areas, hit map, undo, share, zoom via PhotoViewAttacher)
  - `PaletteView.java` and `Palette.java`: the row of color boxes (current color plus 8 recent, saved in
    SharedPreferences); `Palette` holds the rules and is unit tested
  - `ColorStore.java`: SQLite storage of colors per picture area, with sha256 resets
  - `Gradients.java`: color math for the strips (unit tested)
  - `book/`: `Book`, `BookSource`, `Library`; `BookAboutDialog.java` shows a book's About page
- **photoview/**: modified copy of Chris Banes' PhotoView (Apache 2.0, LICENSE in the folder)

### Assets
- Pictures come in books: `app/src/main/assets/books/<code>/book.json` lists a book's pictures, credit line and
  optional About page (parsed by `book/Book.java`, found by `book/Library.java`). The built-in book is `classic`;
  debug builds also have `app/src/debug/assets/books/sample`.
- Saved colors are keyed `<book code>/<file>`; a changed `sha256` in book.json resets that picture's colors.
- Standard Android resources in `res/` directories

## Development Notes

- **Package, namespace and applicationId**: `cloud.virtualsoundnw.coloringbook`. The applicationId is permanent once
  uploaded to Google Play
- **Version**: 1.0 (versionCode 1)
- **R8**: minify and resource shrinking on for release builds; `proguard-rules.pro` has no rules yet
- **Original code**: this repo began as a fork of fomirius/coloringbook, which has no license. None of its code or
  pictures remain; don't bring any back from history

## Special Configurations

- **Gradle Properties**: Custom JVM args for memory management, parallel builds enabled
- **Repositories**: Dependencies resolve from Google and Maven Central only; PhotoView is a local module and Sharp comes from Maven Central, so JitPack is not used. Never commit tokens to `gradle.properties`: put any needed credentials in `~/.gradle/gradle.properties`
- **GitHub Actions**: Has CI workflows for Android builds (`android.yml`, `gradle.yml`)