# Third-Party Notices

DroidClaw includes third-party software. Each dependency and its license are
listed below, matching the resolved `releaseRuntimeClasspath` from
`app/build.gradle.kts` and `gradle/libs.versions.toml` (see also
[THIRD_PARTY_PROOT.md](THIRD_PARTY_PROOT.md) for the bundled PRoot runtime).

## Direct dependencies

| Library | Version | License | Used for |
|---|---|---|---|
| [com.github.woheller69:FreeDroidWarn](https://github.com/woheller69/FreeDroidWarn) | V1.14 | Apache-2.0 | FreeDroid/Google developer verification warning |
| [com.google.android.material:material](https://github.com/material-components/material-components-android) | 1.10.0 | Apache-2.0 | Material Design 3 UI components |
| [androidx.appcompat:appcompat](https://developer.android.com/jetpack/androidx/releases/appcompat) | 1.6.1 | Apache-2.0 | Compatibility UI support |
| [androidx.activity:activity](https://developer.android.com/jetpack/androidx/releases/activity) | 1.8.0 | Apache-2.0 | Activity lifecycle API |
| [androidx.constraintlayout:constraintlayout](https://developer.android.com/jetpack/androidx/releases/constraintlayout) | 2.1.4 | Apache-2.0 | Layout system |
| [androidx.navigation:navigation-fragment / navigation-ui](https://developer.android.com/jetpack/androidx/releases/navigation) | 2.7.5 | Apache-2.0 | Navigation component |
| [androidx.recyclerview:recyclerview](https://developer.android.com/jetpack/androidx/releases/recyclerview) | 1.3.2 | Apache-2.0 | List rendering |
| [com.squareup.okhttp3:okhttp](https://github.com/square/okhttp) | 4.12.0 | Apache-2.0 | HTTP client for LLM APIs |
| [com.google.code.gson:gson](https://github.com/google/gson) | 2.10.1 | Apache-2.0 | JSON parsing |
| [org.apache.commons:commons-compress](https://commons.apache.org/proper/commons-compress/) | 1.27.1 | Apache-2.0 | Archive handling |
| [org.jsoup:jsoup](https://jsoup.org/) | 1.18.1 | MIT | HTML parsing for web content |
| [androidx.security:security-crypto](https://developer.android.com/jetpack/androidx/releases/security) | 1.1.0-alpha06 | Apache-2.0 | EncryptedSharedPreferences for API keys |
| [com.github.mwiede:jsch](https://github.com/mwiede/jsch) | 0.2.18 | LGPL-2.1 | SSH backend for remote shell execution (mwiede fork of sshd/jSch) |
| [androidx.work:work-runtime-ktx](https://developer.android.com/jetpack/androidx/releases/work) | 2.9.0 | Apache-2.0 | Background task execution |
| [io.noties.markwon:core](https://github.com/noties/Markwon) | 4.6.2 | Apache-2.0 | Markdown rendering |
| [io.noties.markwon:ext-strikethrough](https://github.com/noties/Markwon) | 4.6.2 | Apache-2.0 | Markdown strikethrough |
| [io.noties.markwon:ext-tables](https://github.com/noties/Markwon) | 4.6.2 | Apache-2.0 | Markdown tables |
| [io.noties.markwon:ext-tasklist](https://github.com/noties/Markwon) | 4.6.2 | Apache-2.0 | Markdown task lists |
| [com.android.tools:desugar_jdk_libs](https://developer.android.com/studio/write/desugaring) | 2.1.4 | Apache-2.0 | Core library desugaring (Java 11 APIs on older Android) |

Note: jsch is linked as a separate LGPL-2.1 module; see "LGPL components" below.

## Transitive dependencies

All AndroidX/Jetpack libraries below are Apache-2.0 (copyright Google).

- androidx.annotation:annotation — 1.3.0
- androidx.annotation:annotation-experimental — 1.3.0
- androidx.appcompat:appcompat-resources — 1.6.1
- androidx.arch.core:core-common — 2.2.0
- androidx.arch.core:core-runtime — 2.2.0
- androidx.cardview:cardview — 1.0.0
- androidx.collection:collection — 1.1.0
- androidx.collection:collection-ktx — 1.1.0
- androidx.concurrent:concurrent-futures — 1.1.0
- androidx.constraintlayout:constraintlayout-core — 1.0.4
- androidx.coordinatorlayout:coordinatorlayout — 1.1.0
- androidx.core:core — 1.9.0
- androidx.core:core-ktx — 1.9.0
- androidx.cursoradapter:cursoradapter — 1.0.0
- androidx.customview:customview — 1.1.0
- androidx.customview:customview-poolingcontainer — 1.0.0
- androidx.documentfile:documentfile — 1.0.0
- androidx.drawerlayout:drawerlayout — 1.1.1
- androidx.dynamicanimation:dynamicanimation — 1.0.0
- androidx.emoji2:emoji2, emoji2-views-helper — 1.2.0
- androidx.fragment:fragment, fragment-ktx — 1.6.2
- androidx.interpolator:interpolator — 1.0.0
- androidx.legacy:legacy-support-core-utils — 1.0.0
- androidx.lifecycle (common, livedata, livedata-core, livedata-core-ktx, process, runtime, runtime-ktx, service, viewmodel, viewmodel-ktx, viewmodel-savedstate) — 2.6.2
- androidx.loader:loader — 1.0.0
- androidx.localbroadcastmanager:localbroadcastmanager — 1.0.0
- androidx.navigation:navigation-common, navigation-runtime — 2.7.5
- androidx.print:print — 1.0.0
- androidx.profileinstaller:profileinstaller — 1.3.0
- androidx.resourceinspection:resourceinspection-annotation — 1.0.1
- androidx.room (common, ktx, runtime) — 2.5.0
- androidx.savedstate:savedstate, savedstate-ktx — 1.2.1
- androidx.slidingpanelayout:slidingpanelayout — 1.2.0
- androidx.sqlite:sqlite, sqlite-framework — 2.3.0
- androidx.startup:startup-runtime — 1.1.1
- androidx.tracing:tracing — 1.0.0
- androidx.transition:transition — 1.4.1
- androidx.vectordrawable:vectordrawable, vectordrawable-animated — 1.1.0
- androidx.versionedparcelable:versionedparcelable — 1.1.1
- androidx.viewpager:viewpager — 1.0.0
- androidx.viewpager2:viewpager2 — 1.1.0-beta02
- androidx.window:window — 1.0.0
- androidx.work:work-runtime — 2.9.0

Other transitive dependencies:

- [com.atlassian.commonmark:commonmark](https://github.com/commonmark/commonmark-java) — 0.13.0 — BSD-2-Clause (Markdown parser used by Markwon)
- [com.atlassian.commonmark:commonmark-ext-gfm-strikethrough](https://github.com/commonmark/commonmark-java) — 0.13.0 — BSD-2-Clause
- [com.atlassian.commonmark:commonmark-ext-gfm-tables](https://github.com/commonmark/commonmark-java) — 0.13.0 — BSD-2-Clause
- [com.google.crypto.tink:tink-android](https://github.com/tink-crypto/tink-android) — 1.8.0 — Apache-2.0 (via androidx.security)
- [com.google.errorprone:error_prone_annotations](https://github.com/google/errorprone) — 2.15.0 — Apache-2.0
- [com.google.guava:listenablefuture](https://github.com/google/guava) — 1.0 — Apache-2.0
- [com.squareup.okio:okio / okio-jvm](https://github.com/square/okio) — 3.6.0 — Apache-2.0 (via OkHttp)
- [commons-codec:commons-codec](https://commons.apache.org/proper/commons-codec/) — 1.17.1 — Apache-2.0 (via commons-compress)
- [commons-io:commons-io](https://commons.apache.org/proper/commons-io/) — 2.16.1 — Apache-2.0 (via commons-compress)
- [org.apache.commons:commons-lang3](https://commons.apache.org/proper/commons-lang/) — 3.16.0 — Apache-2.0 (via commons-compress)
- [org.jetbrains:annotations](https://github.com/JetBrains/annotations) — 23.0.0 — Apache-2.0
- [org.jetbrains.kotlin:kotlin-stdlib, kotlin-stdlib-common, kotlin-stdlib-jdk7, kotlin-stdlib-jdk8, kotlin-bom](https://github.com/JetBrains/kotlin) — 1.9.10 — Apache-2.0
- [org.jetbrains.kotlinx:kotlinx-coroutines-android, kotlinx-coroutines-core, kotlinx-coroutines-core-jvm, kotlinx-coroutines-bom](https://github.com/Kotlin/kotlinx.coroutines) — 1.7.1 — Apache-2.0

## Bundled native binaries

| Binary | Version | License |
|---|---|---|
| PRoot runtime (`libproot.so`, `libproot-loader.so`, `libproot-loader32.so`) | 5.1.107.102 | GPL-2.0-or-later — see [THIRD_PARTY_PROOT.md](THIRD_PARTY_PROOT.md) |
| libtalloc (`libtalloc.so`) | 2.5.0 | LGPL-3.0 — see [THIRD_PARTY_PROOT.md](THIRD_PARTY_PROOT.md) |
| libandroid-shmem (`libandroid-shmem.so`) | 0.7 | BSD-3-Clause — see [THIRD_PARTY_PROOT.md](THIRD_PARTY_PROOT.md) |

## License texts

The full text of each license referenced above is provided below or linked
from the project page listed.

- Apache License 2.0: <https://www.apache.org/licenses/LICENSE-2.0>
- MIT License: <https://opensource.org/licenses/MIT>
- BSD 2-Clause "Simplified" License: <https://opensource.org/licenses/BSD-2-Clause>
- BSD 3-Clause "New" or "Revised" License (libandroid-shmem): <https://opensource.org/licenses/BSD-3-Clause>
- GNU GPL v2 or later (PRoot binaries): see [THIRD_PARTY_PROOT.md](THIRD_PARTY_PROOT.md)
- GNU Lesser GPL v2.1 (jsch): <https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html>
- GNU Lesser GPL v3.0 (libtalloc): see [THIRD_PARTY_PROOT.md](THIRD_PARTY_PROOT.md)

### LGPL components

`com.github.mwiede:jsch` is licensed under the GNU Lesser General Public
License v2.1. It is distributed as a standalone class-library jar and is
dynamically linked by the application; users may replace or update the jsch
jar without triggering LGPL obligations on DroidClaw's own code. The jsch
source is available at <https://github.com/mwiede/jsch>.
