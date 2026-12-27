# Bundled SESL 9 (One UI 9) libraries

A local Maven folder, so the app builds without a GitHub Packages token. Built from source:

| Source | Commit | Licence |
| --- | --- | --- |
| [tribalfs/sesl-androidx](https://github.com/tribalfs/sesl-androidx) | `3305971` | Apache-2.0 |
| [tribalfs/sesl-material-components-android](https://github.com/tribalfs/sesl-material-components-android) | `c147277` | Apache-2.0 |

`patches/` holds every change made to them: build scripts publish to a local folder without
credentials, and a few unnamed `_` lambda parameters got names so the code compiles for Java 21.

To update, either rebuild from those repositories, or delete this folder and add the authors'
GitHub Packages repositories (they need a token with `read:packages`) to `settings.gradle.kts`.
Library versions are set in `app/build.gradle.kts`.
