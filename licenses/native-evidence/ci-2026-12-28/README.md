# CI runtime evidence after the Apache MINA SSHD 2.21.0 update

The [collection run](https://github.com/kdg1992/keyrook/actions/runs/52356295106)
used commit `776d14ef0d6bed0969969f0941808f49d61f39a2`, application version
1.5.1, Compose Multiplatform 1.12.2, Gradle 9.9.3 and Eclipse Adoptium Temurin
`25.0.5+8-LTS`. It was started manually on the pull request branch, so Release
Please and publication were skipped. All three collection and artifact-upload
steps succeeded; the approval gate then rejected the not yet updated
inventories, as expected. Nothing was tagged or published.

| Target | External runtime artifacts | JDK legal files | JDK legal manifest |
| --- | ---: | ---: | --- |
| Windows x64 | 52 | 253 | Byte-identical to [ci-2026-11-22](../ci-2026-11-22/README.md) |
| Linux x64 | 52 | 254 | Byte-identical to [ci-2026-11-22](../ci-2026-11-22/README.md) |
| macOS ARM64 | 52 | 252 | Byte-identical to [ci-2026-11-22](../ci-2026-11-22/README.md) |

[provenance.json](provenance.json) records the CI artifact identifiers, the ZIP
digests (which match GitHub's artifact API) and the SHA-256 of every retained
file. Each target directory preserves the collector's original
`candidate.properties`, `runtime-artifacts.tsv` and `jdk-legal.sha256`.

Compared with ci-2026-11-22 the set of runtime coordinates is the same; only
Apache MINA SSHD common changed from 2.20.1 to 2.21.0 (SHA-256
`ecd7784170b9f984186e39353b7e3bc020be137a37996ecb2671e292e46a0fbe`), on every
target. Every runtime artifact record and the JDK fields equal the updated
`inventory.properties` of its target. The bundled JDK is unchanged, so its legal
texts remain in [ci-2026-09-23/jdk-notices](../ci-2026-09-23/jdk-notices/) and
the [Temurin evidence](../temurin-25.0.5+8/provenance.json) still applies.
