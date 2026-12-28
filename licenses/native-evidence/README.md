# Native component provenance

This directory contains verified upstream notice texts and artifact provenance.
It is the evidence for the reviewed inventories in [`licenses/native/`](../native/),
which satisfy the packaging approval gate.

[Verified CI evidence from 2026-09-23](ci-2026-09-23/README.md) now preserves
the actual Windows x64, Linux x64 and macOS ARM64 runtime inventories, all JDK
legal-file bytes, official platform SBOMs, and their verified archive provenance.
It also records DNG-related strings in the selected macOS native binaries.
[CI evidence from 2026-10-27](ci-2026-10-27/README.md) records the runtime
inventories after the Compose 1.12.2 and Skiko 0.150.2 update; the JDK and its
legal files are unchanged.
[CI evidence for Temurin 25.0.5+8](ci-2026-10-27-temurin-25.0.5/README.md)
records the same inventories packaged with the October 2026 JDK security update.
[CI evidence from 2026-11-22](ci-2026-11-22/README.md) records the runtime
inventories after the Bouncy Castle 1.87, Apache MINA SSHD 2.20.1 and
kotlinx.serialization 1.13.0 update; the JDK and its legal files are unchanged.
[CI evidence from 2026-12-28](ci-2026-12-28/README.md) records the runtime
inventories after the Apache MINA SSHD 2.21.0 update; the JDK and its legal
files are unchanged.

## Skiko 0.150.2

The release resolves to commit
`caed3841b8725429bb9b9805ff162a40eb7bce47`. Its
[build properties](https://github.com/JetBrains/skiko/blob/caed3841b8725429bb9b9805ff162a40eb7bce47/skiko/gradle.properties)
select Skia `m150-a3f509bf52`, commit
`a3f509bf52564dc8b27940bebe599d77ac0c4ae3`.

[provenance.json](skiko-0.150.2/provenance.json) records the official URL and
SHA-256 of each unmodified notice file. Git preserves their original bytes.
[artifacts.json](skiko-0.150.2/artifacts.json) records all five selected platform
runtime JARs, their Maven Central SHA-256 checksums and every nonempty ZIP entry's
checksum. Artifact bytes were downloaded and checked, without executing natives.
These runtime JARs contain no complete aggregate native license inventory.

Compared with the previously reviewed Skiko 0.150.1 (Skia `m150-1f14f1166a`,
retained in [skiko-0.150.1](skiko-0.150.1/provenance.json)), the Skiko build
script is byte-identical, every notice file listed below has the same bytes and
the Skia DEPS differ only in the `infra_revision` and `task_drivers_revision`
CI tooling pins; all third-party component revisions are unchanged. Skia's
`BUILD.gn` only adds the `SK_GANESH` define for GPU-as-extension builds. The
marker counts and ELF symbols recorded in the additional provenance are the
same as for 0.150.1; only the binary hashes changed.

The pinned [Skiko build DSL](https://github.com/JetBrains/skiko/blob/caed3841b8725429bb9b9805ff162a40eb7bce47/skiko/build.gradle.kts)
declares static linkage of ICU, HarfBuzz, PNG, JPEG, WebP, zlib and Expat along
with Skia's own modules. It additionally declares D3D12MemoryAllocator for
Windows JVM and piex/DNG SDK for macOS JVM. Linux declares dynamic system GL,
X11 and fontconfig libraries, with EGL on ARM64. A declared build input is
evidence for an audit; it is not a proof of the exact reachable contents of
every published binary.

The copied external notices use the revisions selected by Skia's pinned
[DEPS](https://github.com/JetBrains/skia/blob/a3f509bf52564dc8b27940bebe599d77ac0c4ae3/DEPS):

| Component | Commit | Copied notice family |
| --- | --- | --- |
| Expat | `6154446fccefbf3ca644894f598969113b0c7bcd` | COPYING |
| HarfBuzz | `9cb1fee51069b206effb4736e443b038d230789d` | COPYING |
| ICU | `364118a1d9da24bb5b770ac3d762ac144d6da5a4` | LICENSE |
| libjpeg-turbo | `e14cbfaa85529d47f9f55b0f104a579c1061f9ad` | LICENSE.md, README.ijg |
| libpng | `d5515b5b8be3901aac04e5bd8bd5c89f287bcd33` | LICENSE |
| libwebp | `845d5476a866141ba35ac133f856fa62f0b7445f` | COPYING, PATENTS |
| zlib | `646b7f569718921d7d4b5b8e22572ff6c76f2596` | LICENSE |
| D3D12MemoryAllocator | `169895d529dfce00390a20e69c2f516066fe7a3b` | LICENSE.txt |
| piex | `bb217acdca1cc0c16b704669dd6f91a1b509c406` | LICENSE |
| DNG SDK | `dbe0a676450d9b8c71bf00688bb306409b779e90` | LICENSE, source-code/technology terms, NOTICE, PATENTS |

This software is based in part on the work of the Independent JPEG Group.

### DNG SDK requires separate resolution

The selected DNG SDK revision is not covered by Skia's own BSD notice. Its
[Android build metadata](https://android.googlesource.com/platform/external/dng_sdk/+/dbe0a676450d9b8c71bf00688bb306409b779e90/Android.bp)
flags special licensing conditions and includes `legacy_by_exception_only`.
The copied [source-code terms](skiko-0.150.2/dng-sdk-LICENSE.source_code.txt)
include commercial-distribution indemnification and restrictions on documentation.
The review resolved this as follows: the license grants distribution and
sublicensing for any purpose, its notices and attribution are included, and
Keyrook grants a GPL section 7 additional permission for linking with the Skiko
native libraries. See the reviewed `SOURCES.md` of each platform in
[`licenses/native/`](../native/).

### Additional binary component evidence

[Additional provenance](skiko-0.150.2/additional-provenance.json) records a static
inspection of the already checksummed Windows x64, Linux x64 and macOS ARM64
runtime JARs. Native-entry hashes were compared with `artifacts.json`; no native
library was executed. The macOS ARM64 JAR also contains an x64 dylib.

The Linux x64 ELF symbol table contains defined functions in its `.text` section
for `dng_host::Make_dng_image`, `FT_Init_FreeType` and the Wuffs GIF/LZW decoder
initializers. DNG is therefore not solely a macOS audit concern. ASCII DNG markers
occur in Linux and both macOS dylibs. Wuffs markers occur on all three packaging
targets. Counts, representative ELF symbols and binary digests are retained in
the provenance file. These observations do not establish a complete component
inventory; missing strings cannot prove absence.

The pinned [Skia defaults](https://github.com/JetBrains/skia/blob/a3f509bf52564dc8b27940bebe599d77ac0c4ae3/gn/skia.gni)
enable Wuffs, enable FreeType on Linux, and enable DNG when its prerequisites are
available. The [RAW target](https://github.com/JetBrains/skia/blob/a3f509bf52564dc8b27940bebe599d77ac0c4ae3/BUILD.gn)
depends on DNG SDK and piex. The explicit Skiko link list alone is insufficient
to identify all code inside the resulting library.

Unmodified [Wuffs license](skiko-0.150.2/wuffs-LICENSE.txt) and
[FreeType license](skiko-0.150.2/freetype-FTL.txt) files have been added at the
revisions selected by the pinned Skia `DEPS`; their original URLs and SHA-256
digests are in the additional provenance. The selected Wuffs generated C source
is copyright 2017 The Wuffs Authors and declares Apache-2.0. FreeType's FTL text
includes binary-distribution acknowledgement requirements. These notices are
additional evidence, not a completed review of subdirectory exceptions or all
compiled components.

### Remaining native evidence

The [Skia release build](https://github.com/JetBrains/skia/blob/a3f509bf52564dc8b27940bebe599d77ac0c4ae3/tools/skia_release/build.py)
selects bundled dependency implementations and platform-specific graphics options.
Its [archive recipe](https://github.com/JetBrains/skia/blob/a3f509bf52564dc8b27940bebe599d77ac0c4ae3/tools/skia_release/archive.py)
copies some external license files; it is not an aggregate licensing report.
Per-file/subdirectory exceptions, generated Unicode data, graphics extensions,
compiler runtimes and any installer-embedded auxiliary code still require review.
Skiko also declares optional Windows ANGLE runtime artifacts separately; an audit
must distinguish these from the core runtime JAR instead of assuming their presence.

## Temurin 25 source provenance

The workflow selects Temurin major version 25, so a later run can resolve a newer
patch release. The official API resolved `jdk-25.0.4.1+1` during this review.
[Temurin provenance](temurin-25.0.4.1+1/provenance.json) records its official
source-archive URL, the publisher's archive SHA-256, source commit and build-recipe
commit. The archive has now been downloaded and independently rehashed, matching
the published checksum. Root
LICENSE, ASSEMBLY_EXCEPTION and ADDITIONAL_LICENSE_INFO were retrieved at the
recorded source commit and their actual file hashes are recorded. Their bytes
also match the downloaded source archive.

The release provides platform-specific SBOMs, including
[Windows x64](https://github.com/adoptium/temurin25-binaries/releases/download/jdk-25.0.4.1%2B1/OpenJDK25U-sbom_x64_windows_hotspot_25.0.4.1_1.json),
[Linux x64](https://github.com/adoptium/temurin25-binaries/releases/download/jdk-25.0.4.1%2B1/OpenJDK25U-sbom_x64_linux_hotspot_25.0.4.1_1.json)
and [macOS ARM64](https://github.com/adoptium/temurin25-binaries/releases/download/jdk-25.0.4.1%2B1/OpenJDK25U-sbom_aarch64_mac_hotspot_25.0.4.1_1.json).
The SBOMs and their metadata are now retained locally in this directory. Their
versions match the CI inventories. All collected legal files and paths match
the official platform JDK archives; the per-platform `jdk.legal.sha256` values
are retained with the CI evidence. This is not a comparison of every installed
executable, nor a complete redistribution approval. A locally installed Oracle
JDK is not evidence for a Temurin package.

### Temurin 25.0.5+8

The October 2026 security update `jdk-25.0.5+8` replaces 25.0.4.1+1 in release
packaging. [Its provenance](temurin-25.0.5+8/provenance.json) records the source
archive (downloaded, matching the published SHA-256 and the release metadata),
source commit `7ec19fb1eda7e42498b7ee4ebde29f77aa961a1c` and the build-recipe
commit, and under `runtimeArchives` the official Windows x64, Linux x64 and
macOS ARM64 JDK archives with their published SHA-256, which the release workflow
downloads and verifies. All three archives were downloaded and match those
checksums. The root LICENSE, ASSEMBLY_EXCEPTION and ADDITIONAL_LICENSE_INFO at the
source commit, in the source archive and of 25.0.4.1+1 are byte-identical. The
`legal/` directories of the three official archives, with symbolic links
resolved, produce exactly the same per-file manifests and `jdk.legal.sha256`
values as 25.0.4.1+1, so the retained notices in
[ci-2026-09-23/jdk-notices](ci-2026-09-23/jdk-notices/) still apply. The platform
SBOMs and their metadata are retained in that directory and name `25.0.5+8-LTS`.
