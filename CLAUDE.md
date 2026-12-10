# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

This is an Android coloring book application that allows users to color SVG vector images. The app demonstrates SVG usage in Android and includes custom touch-based color selection and painting functionality.

## Key Dependencies and Libraries

- **PhotoView**: Custom fork from `https://github.com/chrisbanes/PhotoView` (in `photoview/` module)
- **Sharp library**: For SVG rendering from `https://github.com/Pixplicity/sharp` (in `vectimage/` module)
- **Android SDK**: Target/Compile SDK 36, Min SDK 26
- **Java**: Source and target are Java 17. Gradle runs its daemon on JDK 21 (`gradle/gradle-daemon-jvm.properties`) and downloads that JDK itself if it is missing; launching the wrapper needs JDK 17 or newer

## Build Commands

**Important**: Launching Gradle needs JDK 17 or newer (Java 11 fails). Gradle provisions the JDK 21 daemon on its own. The repo has no `gradlew.bat`, so run the wrapper from Git Bash (`./gradlew`) or use Android Studio.

- **Build**: `./gradlew build`
- **Assemble**: `./gradlew assemble`
- **Tests**: `./gradlew test` and `./gradlew connectedAndroidTest`
- **Lint**: `./gradlew lint` (uses lint-baseline.xml)
- **Clean**: `./gradlew clean`

## Architecture

### Module Structure
- **app/**: Main Android application module
  - Core activity: `MainActivity.java` - handles color picker UI and main app logic
  - Custom views: `PhilImageView.java` (main coloring canvas), `BrushImageView.java`, `VectorImageView.java`
  - Database: SQLite with `DataBaseHelper.java`, `SectorsDAO.java`, `dbsDAO.java`
- **photoview/**: Custom photo viewing library (fork)
- **vectimage/**: SVG vector image handling library

### Key Components
- **MainActivity**: Main activity with color picker gradients, touch handling, and menu actions (share, undo, clear)
- **PhilImageView**: Central coloring canvas that extends VectorImageView with PhotoView integration
- **BrushImageView**: Displays current brush/color selection
- **VectorImageView**: Base class for SVG rendering and touch interaction
- **Database Layer**: SQLite storage for sector coloring data

### Assets
- Pictures come in books: `app/src/main/assets/books/<code>/book.json` lists a book's pictures, credit line and
  optional About page (parsed by `book/Book.java`, found by `book/Library.java`). The built-in book is `classic`;
  debug builds also have `app/src/debug/assets/books/sample`. `brush7.svg` (the color brush) stays in `assets/`.
- Saved colors are keyed `<book code>/<file>`; a changed `sha256` in book.json resets that picture's colors.
- Standard Android resources in `res/` directories

## Development Notes

- **Namespace**: `ml.formi.apps` (note: there's a typo in namespace vs package name `ml.fomi.apps`)
- **Version**: Currently 2.3.0 (versionCode 5)
- **ProGuard**: Enabled for release builds with custom rules in `proguard-rules.pro`
- **Lint**: Uses baseline file at `app/lint-baseline.xml`

## Special Configurations

- **Gradle Properties**: Custom JVM args for memory management, parallel builds enabled
- **Repositories**: Dependencies resolve from Google and Maven Central only; PhotoView and Sharp are local modules, so JitPack is not used. Never commit tokens to `gradle.properties`: put any needed credentials in `~/.gradle/gradle.properties`
- **GitHub Actions**: Has CI workflows for Android builds (`android.yml`, `gradle.yml`)