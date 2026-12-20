# Third-party licenses

Lethe itself is released under the [MIT License](../LICENSE). This page lists
every third-party component in the distributed Android APK and the Rust sync
server, with the license each one offers.

License expressions use the [SPDX](https://spdx.org/licenses/) short forms. A
choice such as `MIT OR Apache-2.0` means the component may be used under either
license; Lethe relies on the MIT option where a choice exists. Full license
texts for TagLib, utfcpp and quickjs-ng are vendored under `third_party/`; the
remaining texts ship with each dependency's source archive and are available
from the upstream project. The human-readable summary is in
[`NOTICE`](../NOTICE).

## Android app

| Component | Version | License |
| --- | --- | --- |
| AndroidX Core KTX | 1.19.1 | Apache-2.0 |
| AndroidX Activity Compose | 1.13.0 | Apache-2.0 |
| AndroidX DocumentFile | 1.1.0 | Apache-2.0 |
| AndroidX Fragment | 1.5.4 | Apache-2.0 |
| AndroidX Lifecycle (runtime, compose) | 2.11.1 | Apache-2.0 |
| AndroidX Core Splashscreen | 1.2.0 | Apache-2.0 |
| AndroidX Navigation Compose | 2.10.2 | Apache-2.0 |
| AndroidX Hilt (navigation, work, compiler) | 1.4.0 | Apache-2.0 |
| AndroidX WorkManager | 2.12.0 | Apache-2.0 |
| AndroidX Paging (runtime, compose) | 3.5.3 | Apache-2.0 |
| AndroidX DataStore Preferences | 1.3.0 | Apache-2.0 |
| AndroidX Room 3 (runtime, paging, compiler) | 3.0.3 | Apache-2.0 |
| Jetpack Compose (UI, Material3, tooling) | 2026.11.01 BOM | Apache-2.0 |
| AndroidX Media3 (ExoPlayer, session, UI) | 1.11.1 | Apache-2.0 |
| Hilt / Dagger | 2.60.1 | Apache-2.0 |
| Kotlin standard library and Compose compiler | 2.2.10 | Apache-2.0 |
| KotlinX Coroutines | 1.11.0 | Apache-2.0 |
| KotlinX Serialization JSON | 1.9.0 | Apache-2.0 |
| OkHttp | 5.5.1 | Apache-2.0 |
| Coil 3 (compose) | 3.4.0 | Apache-2.0 |
| Haze (blur, core) | 1.7.2 | Apache-2.0 |
| Chaquopy | 17.2.0 | MIT |
| Python runtime | 3.13.16 | PSF-2.0 |
| yt-dlp | 2026.12.12 | Unlicense |
| yt-dlp-ejs | 0.9.0 | Unlicense AND MIT AND ISC |
| Brotli | 1.1.0 | MIT |
| certifi | 2026.11.20 | MPL-2.0 |
| pycryptodomex | 3.21.0 | BSD-2-Clause OR Unlicense |
| requests | 2.34.2 | Apache-2.0 |
| urllib3 | 2.8.1 | MIT |
| websockets | 17.4 | BSD-3-Clause |
| charset-normalizer | 3.5.3 | MIT |
| idna | 3.22 | BSD-3-Clause |
| quickjs-ng (vendored) | 0.18.0 | MIT |
| ffmpeg-kit-audio (AAR) | 8.1.7 | LGPL-3.0 |
| FFmpeg and bundled audio codecs (in ffmpeg-kit-audio) | 8.1 line | LGPL-3.0 and component licenses |
| smart-exception-java | 0.2.1 | BSD-3-Clause |
| smart-exception-common | 0.2.1 | BSD-3-Clause |
| TagLib | 2.3.2 | LGPL-2.1 or MPL-1.1 |
| utfcpp (vendored with TagLib) | bundled | BSL-1.0 |
| JetBrains Mono | bundled | OFL-1.1 |
| Noto Sans Old Persian | design asset only | OFL-1.1 |

The APK also contains the Kotlin runtime and the transitive AndroidX/Compose
libraries they depend on. All of those are Apache-2.0. The Python packages are
installed into the APK by Chaquopy for Python 3.13; their Android wheels come
from PyPI and the Chaquopy package repository. `mutagen` is deliberately not
installed or shipped (yt-dlp's optional GPL-2.0-or-later tag dependency);
TagLib handles all tag embedding.

Test-only dependencies (not shipped in the APK or the server image):

| Component | Version | License |
| --- | --- | --- |
| JUnit 4 | 4.13.2 | EPL-1.0 |
| AndroidX Test JUnit, Runner and Espresso | 1.3.0 / 1.7.0 / 3.7.0 | Apache-2.0 |
| AndroidX Paging Testing and Room Testing | 3.5.3 / 3.0.3 | Apache-2.0 |
| OkHttp MockWebServer | 5.5.1 | Apache-2.0 |
| Hilt Android Testing | 2.60.1 | Apache-2.0 |
| Compose UI Test (JUnit4, accessibility, manifest) | 2026.11.01 BOM | Apache-2.0 |

## Native and font assets

### TagLib 2.3.2

Copyright (C) 2002-2026 the TagLib authors. TagLib is linked dynamically as
`libtag.so` and is offered under the GNU Lesser General Public License 2.1 or
the Mozilla Public License 1.1. The vendored source and both license texts are
in `third_party/taglib/`.

### utfcpp

Copyright (C) 2006 Nemanja Trifunovic. Distributed under the Boost Software
License 1.0. Vendored with TagLib under `third_party/taglib/3rdparty/utfcpp/`.

### JetBrains Mono

Copyright 2020 The JetBrains Mono Project Authors. Distributed under the SIL
Open Font License 1.1. Source: <https://github.com/JetBrains/JetBrainsMono>.
The subset bundled in the app is `app/src/main/res/font/jetbrains_mono.ttf`.

### Noto Sans Old Persian

Copyright 2022 The Noto Project Authors. Distributed under the SIL Open Font
License 1.1. The font is used to derive the Old Persian *la* glyph path for the
launcher mark; the complete license text is
`docs/mockups/assets/fonts/NotoSansOldPersian-OFL.txt`. Source:
<https://github.com/notofonts/old-persian>.

### On-device download engine

- **Chaquopy 17.2.0** (MIT) — Python SDK for Android. Source:
  <https://github.com/chaquo/chaquopy>.
- **Python 3.13.16** (PSF-2.0) — runtime embedded by Chaquopy. Source:
  <https://www.python.org/>. License:
  <https://docs.python.org/3/license.html>.
- **yt-dlp 2026.12.12** (Unlicense) — video/playlist extractor and audio
  downloader. Source: <https://github.com/yt-dlp/yt-dlp>.
- **yt-dlp-ejs 0.9.0** (Unlicense AND MIT AND ISC) — YouTube EJS solver scripts
  used with yt-dlp. Source: <https://github.com/yt-dlp/yt-dlp-ejs>.
- **Brotli 1.1.0** (MIT) — Brotli decompression for yt-dlp requests. Source:
  <https://github.com/google/brotli>.
- **certifi 2026.11.20** (MPL-2.0) — CA bundle used by Python TLS. Source:
  <https://github.com/certifi/python-certifi>.
- **pycryptodomex 3.21.0** (BSD-2-Clause OR Unlicense) — AES decryption for
  yt-dlp. Source: <https://github.com/Legrandin/pycryptodome>.
- **requests 2.34.2** (Apache-2.0), **urllib3 2.8.1** (MIT),
  **charset-normalizer 3.5.3** (MIT) and **idna 3.22** (BSD-3-Clause) — HTTP
  support for yt-dlp. Sources: <https://github.com/psf/requests>,
  <https://github.com/urllib3/urllib3>,
  <https://github.com/jawah/charset_normalizer> and
  <https://github.com/kjd/idna>.
- **websockets 17.4** (BSD-3-Clause) — websocket transport for yt-dlp. Source:
  <https://github.com/python-websockets/websockets>.
- **quickjs-ng 0.18.0** (MIT) — vendored JavaScript engine at
  `third_party/quickjs-ng/` (license text `third_party/quickjs-ng/LICENSE`),
  built per ABI as `libqjs.so`. Source:
  <https://github.com/quickjs-ng/quickjs>.
- **ffmpeg-kit-audio 8.1.7** (LGPL-3.0) — `dev.ffmpegkit-maintained` AAR
  containing FFmpeg 8.1 line and its audio components. Source and license
  texts: <https://github.com/ffmpegkit-maintained/ffmpeg> and
  <https://github.com/ffmpegkit-maintained/ffmpeg/releases>; the AAR bundles
  FFmpeg, LAME, Opus, Ogg/Vorbis and other codec notices under `res/raw/`
  (`license.txt`, `license_lame.txt`, `license_opus.txt`, `license_libogg.txt`,
  `license_libvorbis.txt` and the other codec license resources).
- **smart-exception-java 0.2.1** and **smart-exception-common 0.2.1**
  (BSD-3-Clause) — FFmpegKit's exception serialization runtime; the AAR POM
  omits this required dependency, so it is declared explicitly. Source:
  <https://github.com/tanersener/smart-exception>.
- **mutagen** is not installed or shipped.

## Rust sync server

The server binary statically links the crates below. The table is generated
from `server/Cargo.lock`; the license column is the SPDX expression declared by
each crate. Crates offering a choice are used under the MIT or Apache-2.0
option. Development-only crates (`http-body-util`, `tower`) are included because
they appear in the lock file.

| Crate | Version | License |
| --- | --- | --- |
| adler2 | 2.0.1 | 0BSD OR MIT OR Apache-2.0 |
| aho-corasick | 1.1.5 | Unlicense OR MIT |
| allocator-api2 | 0.2.22 | MIT OR Apache-2.0 |
| anstream | 1.0.1 | MIT OR Apache-2.0 |
| anstyle | 1.0.15 | MIT OR Apache-2.0 |
| anstyle-parse | 1.0.1 | MIT OR Apache-2.0 |
| anstyle-query | 1.1.6 | MIT OR Apache-2.0 |
| anstyle-wincon | 3.0.12 | MIT OR Apache-2.0 |
| atoi | 2.0.0 | MIT |
| atomic-waker | 1.1.2 | Apache-2.0 OR MIT |
| autocfg | 1.5.1 | Apache-2.0 OR MIT |
| axum | 0.8.9 | MIT |
| axum-core | 0.5.6 | MIT |
| base64 | 0.22.1 | MIT OR Apache-2.0 |
| bitflags | 2.13.2 | MIT OR Apache-2.0 |
| block-buffer | 0.12.1 | MIT OR Apache-2.0 |
| bumpalo | 3.20.4 | MIT OR Apache-2.0 |
| byteorder | 1.5.1 | Unlicense OR MIT |
| bytes | 1.12.2 | MIT |
| cc | 1.13.0 | MIT OR Apache-2.0 |
| cfg-if | 1.0.5 | MIT OR Apache-2.0 |
| chacha20 | 0.10.2 | MIT OR Apache-2.0 |
| clap | 4.6.10 | MIT OR Apache-2.0 |
| clap_builder | 4.6.10 | MIT OR Apache-2.0 |
| clap_derive | 4.6.9 | MIT OR Apache-2.0 |
| clap_lex | 1.1.2 | MIT OR Apache-2.0 |
| cmov | 0.5.4 | Apache-2.0 OR MIT |
| colorchoice | 1.0.6 | MIT OR Apache-2.0 |
| const-oid | 0.10.3 | Apache-2.0 OR MIT |
| cpufeatures | 0.3.1 | MIT OR Apache-2.0 |
| crc | 3.4.0 | MIT OR Apache-2.0 |
| crc-catalog | 2.5.0 | MIT OR Apache-2.0 |
| crc32fast | 1.5.6 | MIT OR Apache-2.0 |
| crossbeam-queue | 0.3.14 | MIT OR Apache-2.0 |
| crossbeam-utils | 0.8.23 | MIT OR Apache-2.0 |
| crypto-common | 0.2.2 | MIT OR Apache-2.0 |
| ctutils | 0.4.9 | Apache-2.0 OR MIT |
| deranged | 0.5.9 | MIT OR Apache-2.0 |
| digest | 0.11.3 | MIT OR Apache-2.0 |
| displaydoc | 0.2.7 | MIT OR Apache-2.0 |
| dotenvy | 0.15.7 | MIT |
| either | 1.19.0 | MIT OR Apache-2.0 |
| equivalent | 1.0.3 | Apache-2.0 OR MIT |
| errno | 0.3.15 | MIT OR Apache-2.0 |
| etcetera | 0.11.0 | MIT OR Apache-2.0 |
| event-listener | 5.4.2 | Apache-2.0 OR MIT |
| fastrand | 2.5.0 | Apache-2.0 OR MIT |
| filetime | 0.2.30 | MIT/Apache-2.0 |
| find-msvc-tools | 0.1.17 | MIT OR Apache-2.0 |
| flate2 | 1.1.11 | MIT OR Apache-2.0 |
| flume | 0.12.0 | Apache-2.0/MIT |
| foldhash | 0.2.0 | Zlib |
| form_urlencoded | 1.2.3 | MIT OR Apache-2.0 |
| fs2 | 0.4.3 | MIT/Apache-2.0 |
| futures-channel | 0.3.34 | MIT OR Apache-2.0 |
| futures-core | 0.3.34 | MIT OR Apache-2.0 |
| futures-executor | 0.3.34 | MIT OR Apache-2.0 |
| futures-intrusive | 0.5.0 | MIT OR Apache-2.0 |
| futures-io | 0.3.34 | MIT OR Apache-2.0 |
| futures-sink | 0.3.34 | MIT OR Apache-2.0 |
| futures-task | 0.3.34 | MIT OR Apache-2.0 |
| futures-util | 0.3.34 | MIT OR Apache-2.0 |
| generic-array | 0.14.9 | MIT |
| getrandom | 0.4.3 | MIT OR Apache-2.0 |
| hashbrown | 0.16.1 | MIT OR Apache-2.0 |
| hashbrown | 0.17.2 | MIT OR Apache-2.0 |
| hashlink | 0.11.1 | MIT OR Apache-2.0 |
| heck | 0.5.0 | MIT OR Apache-2.0 |
| hex | 0.4.3 | MIT OR Apache-2.0 |
| hkdf | 0.13.0 | MIT OR Apache-2.0 |
| hmac | 0.13.0 | MIT OR Apache-2.0 |
| http | 1.6.0 | MIT OR Apache-2.0 |
| http-body | 1.1.0 | MIT |
| http-body-util | 0.1.5 | MIT |
| httparse | 1.10.1 | MIT OR Apache-2.0 |
| httpdate | 1.0.3 | MIT OR Apache-2.0 |
| hybrid-array | 0.4.15 | MIT OR Apache-2.0 |
| hyper | 1.13.0 | MIT |
| hyper-util | 0.1.21 | MIT |
| icu_collections | 2.4.0 | Unicode-3.0 |
| icu_locale_core | 2.4.0 | Unicode-3.0 |
| icu_normalizer | 2.4.0 | Unicode-3.0 |
| icu_normalizer_data | 2.4.0 | Unicode-3.0 |
| icu_properties | 2.4.0 | Unicode-3.0 |
| icu_properties_data | 2.4.0 | Unicode-3.0 |
| icu_provider | 2.4.0 | Unicode-3.0 |
| idna | 1.1.0 | MIT OR Apache-2.0 |
| idna_adapter | 1.2.2 | Apache-2.0 OR MIT |
| indexmap | 2.14.2 | Apache-2.0 OR MIT |
| is_terminal_polyfill | 1.70.2 | MIT OR Apache-2.0 |
| itoa | 1.0.19 | MIT OR Apache-2.0 |
| js-sys | 0.3.107 | MIT OR Apache-2.0 |
| lazy_static | 1.5.1 | MIT OR Apache-2.0 |
| lethe-server | 0.4.1 | MIT |
| libc | 0.2.191 | MIT OR Apache-2.0 |
| libredox | 0.1.25 | MIT |
| libsqlite3-sys | 0.40.0 | MIT |
| linux-raw-sys | 0.12.1 | Apache-2.0 WITH LLVM-exception OR Apache-2.0 OR MIT |
| litemap | 0.8.3 | Unicode-3.0 |
| lock_api | 0.4.14 | MIT OR Apache-2.0 |
| log | 0.4.35 | MIT OR Apache-2.0 |
| matchers | 0.2.0 | MIT |
| matchit | 0.8.4 | MIT AND BSD-3-Clause |
| md-5 | 0.11.0 | MIT OR Apache-2.0 |
| memchr | 2.8.4 | Unlicense OR MIT |
| mime | 0.3.18 | MIT OR Apache-2.0 |
| miniz_oxide | 0.9.1 | MIT OR Zlib OR Apache-2.0 |
| mio | 1.2.5 | MIT |
| nu-ansi-term | 0.50.3 | MIT |
| num-conv | 0.2.2 | MIT OR Apache-2.0 |
| num-traits | 0.2.19 | MIT OR Apache-2.0 |
| objc2-core-foundation | 0.3.2 | Zlib OR Apache-2.0 OR MIT |
| objc2-system-configuration | 0.3.2 | Zlib OR Apache-2.0 OR MIT |
| once_cell | 1.21.4 | MIT OR Apache-2.0 |
| once_cell_polyfill | 1.70.2 | MIT OR Apache-2.0 |
| parking | 2.2.1 | Apache-2.0 OR MIT |
| parking_lot | 0.12.5 | MIT OR Apache-2.0 |
| parking_lot_core | 0.9.12 | MIT OR Apache-2.0 |
| percent-encoding | 2.3.2 | MIT OR Apache-2.0 |
| pin-project-lite | 0.2.19 | Apache-2.0 OR MIT |
| pkg-config | 0.3.34 | MIT OR Apache-2.0 |
| potential_utf | 0.1.6 | Unicode-3.0 |
| powerfmt | 0.2.1 | MIT OR Apache-2.0 |
| proc-macro2 | 1.0.107 | MIT OR Apache-2.0 |
| quote | 1.0.47 | MIT OR Apache-2.0 |
| r-efi | 6.0.0 | MIT OR Apache-2.0 OR LGPL-2.1-or-later |
| rand | 0.10.4 | MIT OR Apache-2.0 |
| rand_core | 0.10.1 | MIT OR Apache-2.0 |
| redox_syscall | 0.5.18 | MIT |
| regex-automata | 0.4.19 | MIT OR Apache-2.0 |
| regex-syntax | 0.8.12 | MIT OR Apache-2.0 |
| rustix | 1.1.6 | Apache-2.0 WITH LLVM-exception OR Apache-2.0 OR MIT |
| rustversion | 1.0.23 | MIT OR Apache-2.0 |
| ryu | 1.0.23 | Apache-2.0 OR BSL-1.0 |
| scopeguard | 1.2.0 | MIT OR Apache-2.0 |
| serde | 1.0.229 | MIT OR Apache-2.0 |
| serde_core | 1.0.229 | MIT OR Apache-2.0 |
| serde_derive | 1.0.229 | MIT OR Apache-2.0 |
| serde_json | 1.0.154 | MIT OR Apache-2.0 |
| serde_path_to_error | 0.1.20 | MIT OR Apache-2.0 |
| serde_urlencoded | 0.7.1 | MIT/Apache-2.0 |
| sha1 | 0.11.0 | MIT OR Apache-2.0 |
| sha2 | 0.11.3 | MIT OR Apache-2.0 |
| sharded-slab | 0.1.7 | MIT |
| shlex | 2.0.1 | MIT OR Apache-2.0 |
| signal-hook-registry | 1.4.9 | MIT OR Apache-2.0 |
| simd-adler32 | 0.3.10 | MIT |
| slab | 0.4.12 | MIT |
| smallvec | 1.16.6 | MIT OR Apache-2.0 |
| socket2 | 0.6.5 | MIT OR Apache-2.0 |
| spin | 0.9.9 | MIT |
| sqlx | 0.9.1 | MIT OR Apache-2.0 |
| sqlx-core | 0.9.1 | MIT OR Apache-2.0 |
| sqlx-macros | 0.9.1 | MIT OR Apache-2.0 |
| sqlx-macros-core | 0.9.1 | MIT OR Apache-2.0 |
| sqlx-mysql | 0.9.1 | MIT OR Apache-2.0 |
| sqlx-postgres | 0.9.1 | MIT OR Apache-2.0 |
| sqlx-sqlite | 0.9.1 | MIT OR Apache-2.0 |
| stable_deref_trait | 1.2.1 | MIT OR Apache-2.0 |
| stringprep | 0.1.5 | MIT/Apache-2.0 |
| strsim | 0.11.1 | MIT |
| subtle | 2.6.1 | BSD-3-Clause |
| syn | 2.0.119 | MIT OR Apache-2.0 |
| syn | 3.0.10 | MIT OR Apache-2.0 |
| sync_wrapper | 1.0.3 | Apache-2.0 |
| synstructure | 0.14.0 | MIT |
| tar | 0.4.46 | MIT OR Apache-2.0 |
| tempfile | 3.27.0 | MIT OR Apache-2.0 |
| thiserror | 2.0.21 | MIT OR Apache-2.0 |
| thiserror-impl | 2.0.21 | MIT OR Apache-2.0 |
| thread_local | 1.1.10 | MIT OR Apache-2.0 |
| time | 0.3.55 | MIT OR Apache-2.0 |
| time-core | 0.1.9 | MIT OR Apache-2.0 |
| time-macros | 0.2.32 | MIT OR Apache-2.0 |
| tinystr | 0.8.5 | Unicode-3.0 |
| tinyvec | 1.13.3 | Zlib OR Apache-2.0 OR MIT |
| tokio | 1.54.1 | MIT |
| tokio-macros | 2.7.2 | MIT |
| tokio-stream | 0.1.19 | MIT |
| tokio-util | 0.7.20 | MIT |
| tower | 0.5.3 | MIT |
| tower-http | 0.6.11 | MIT |
| tower-layer | 0.3.3 | MIT |
| tower-service | 0.3.3 | MIT |
| tracing | 0.1.44 | MIT |
| tracing-attributes | 0.1.31 | MIT |
| tracing-core | 0.1.36 | MIT |
| tracing-log | 0.2.0 | MIT |
| tracing-subscriber | 0.3.23 | MIT |
| typenum | 1.20.1 | MIT OR Apache-2.0 |
| unicode-bidi | 0.3.18 | MIT OR Apache-2.0 |
| unicode-ident | 1.0.27 | (MIT OR Apache-2.0) AND Unicode-3.0 |
| unicode-normalization | 0.1.26 | (MIT OR Apache-2.0) AND Unicode-3.0 |
| unicode-properties | 0.1.5 | (MIT OR Apache-2.0) AND Unicode-3.0 |
| url | 2.5.9 | MIT OR Apache-2.0 |
| utf8_iter | 1.1.0 | Apache-2.0 OR MIT |
| utf8parse | 0.2.2 | Apache-2.0 OR MIT |
| utf_types | 1.0.0 | Apache-2.0 OR MIT |
| uuid | 1.29.3 | Apache-2.0 OR MIT |
| valuable | 0.1.1 | MIT |
| vcpkg | 0.2.15 | MIT/Apache-2.0 |
| version_check | 0.9.5 | MIT/Apache-2.0 |
| wasi | 0.11.1+wasi-snapshot-preview1 | Apache-2.0 WITH LLVM-exception OR Apache-2.0 OR MIT |
| wasm-bindgen | 0.2.130 | MIT OR Apache-2.0 |
| wasm-bindgen-macro | 0.2.130 | MIT OR Apache-2.0 |
| wasm-bindgen-macro-support | 0.2.130 | MIT OR Apache-2.0 |
| wasm-bindgen-shared | 0.2.130 | MIT OR Apache-2.0 |
| web-sys | 0.3.107 | MIT OR Apache-2.0 |
| whoami | 2.1.3 | Apache-2.0 OR BSL-1.0 OR MIT |
| winapi | 0.3.9 | MIT/Apache-2.0 |
| winapi-i686-pc-windows-gnu | 0.4.0 | MIT/Apache-2.0 |
| winapi-x86_64-pc-windows-gnu | 0.4.0 | MIT/Apache-2.0 |
| windows-link | 0.2.1 | MIT OR Apache-2.0 |
| windows-sys | 0.61.2 | MIT OR Apache-2.0 |
| writeable | 0.6.4 | Unicode-3.0 |
| xattr | 1.7.0 | MIT OR Apache-2.0 |
| yoke | 0.8.4 | Unicode-3.0 |
| yoke-derive | 0.8.4 | Unicode-3.0 |
| zerofrom | 0.1.8 | Unicode-3.0 |
| zerofrom-derive | 0.1.8 | Unicode-3.0 |
| zerotrie | 0.2.5 | Unicode-3.0 |
| zerovec | 0.11.9 | Unicode-3.0 |
| zerovec-derive | 0.11.7 | Unicode-3.0 |
| zlib-rs | 0.6.9 | Zlib |
| zmij | 1.0.23 | MIT |

The Rust toolchain, Cargo, Gradle, the Android Gradle Plugin, KSP, the Android
NDK and CMake are build tools. They are not distributed in the APK or the
server image.

## Reporting a licensing problem

Open a private security advisory or contact the maintainer if a notice is
missing or incorrect. Include the component, version and the file that
distributes it.
