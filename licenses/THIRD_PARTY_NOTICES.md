# Third-party notices

No project-wide license has been selected by this repository packaging. The
project's included third-party code retains its own licenses.

## Bundled source and tools

- **Three.js revision 160**: the existing
  `app/src/main/assets/games/neon-strike/libs/three.module.js` carries
  its original MIT header and is unchanged. See
  [the included MIT notice](licenses/three.js-MIT.txt) and
  [upstream r160 license](https://github.com/mrdoob/three.js/blob/r160/LICENSE).
- **Gradle wrapper**: included wrapper scripts and JAR retain upstream
  Apache 2.0 license headers/metadata. The license embedded in the existing
  JAR is reproduced in [licenses/gradle-wrapper-LICENSE.txt](licenses/gradle-wrapper-LICENSE.txt).

## Build-time and Android library dependencies

Gradle resolves the pinned dependencies in build.gradle.kts and
app/build.gradle.kts, including Android Gradle Plugin, Kotlin, AndroidX Core,
AndroidX WebKit, and ZXing Android Embedded (with its transitive ZXing Core
dependency). Upstream sources and license information:

- [AndroidX source](https://github.com/androidx/androidx)
- [Android Gradle Plugin source](https://android.googlesource.com/platform/tools/base/)
- [Kotlin](https://github.com/JetBrains/kotlin)
- [ZXing Android Embedded](https://github.com/journeyapps/zxing-android-embedded)
- [ZXing](https://github.com/zxing/zxing)
- [Gradle](https://github.com/gradle/gradle)

Resolved dependency binaries and caches are not stored here. This list is an
informational notice, not a comprehensive license audit of every possible
transitive artifact or a legal opinion.

The external 2048 and Floating-Thumb Dungeon games used for compatibility
testing are not bundled. The included game demonstrations and ZIP fixtures
are the existing project-generated examples.
