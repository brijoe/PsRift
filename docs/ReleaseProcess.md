# Release process

This is the required release procedure, **not a statement that CI, signing automation or a GitHub Release has already been deployed**. `0.3.0-preview.1` is a development-preview target until its exact artifacts and release evidence are produced. See [Testing](Testing.md) and [Changelog](../CHANGELOG.md).

## Release classes

| Class | Purpose | Signing / disclosure |
|---|---|---|
| Local debug APK | Authorized development and device checks | Debug-signed; not a production-signed release. Do not upload its private key. |
| Signed prerelease | Limited public testing of an identified commit | Maintainer-controlled release key; GitHub prerelease flag; explicit known issues and test limits. |
| Stable release | A separate future quality decision | Requires a completed supported-device matrix, maintenance/update plan and resolved release blockers; a preview tag cannot imply this. |

Do not publish a binary called “release” merely because `assembleRelease` ran. Verify the APK signature, origin, application ID and update compatibility. A debug APK may only be attached if clearly labelled as such; it must never be misrepresented as production-signed. Replacing a debug install with a differently signed prerelease may require uninstalling and losing local pairing/preferences—tell users before doing it.

## 1. Freeze the candidate

1. Select the source commit and target version; align application version, changelog and release notes. Record component-specific versions if the SteamOS launcher uses a separate version.
2. Ensure tracked sources are clean and intended changes are committed. Review submodule changes explicitly.
3. Capture build host architecture, JDK/Gradle/SDK/Qt/compiler versions, dependency locks and exact native-library provenance.
4. Review [COPYING](../COPYING), dependency notices, upstream modifications and the source-bundle contents.
5. Preserve the current-user evidence boundary: Android video and LAN wake have been user-confirmed in the 0.2.x sequence; audio/full physical input and current-preview performance are not thereby certified. SteamOS is a launcher integration without a real-device result.

An updated Compose launcher uses pre-release UI dependencies. Call that out in release notes and require new UI regression rather than carrying forward old Views screenshots or checks.

## Verification gates

Run and archive sanitized summaries for each gate. Do not substitute one category for another.

### Source / policy

- JavaScript unit tests and generated HTML consistency: `npm test` and `npm run check:build`.
- Android pure-Java policy tests, including cancellation, input merging/chords, telemetry invalid/stale values and readiness/wake behavior. Commands are in [Testing](Testing.md#local-deterministic-checks).
- Pinned JNI hash: `python3 scripts/verifyNative.py`.
- Formatting/diff checks and dependency/native provenance review.

### Android build and device

- Compile the exact app and selected instrumentation runner using the reviewed Gradle version/wrapper.
- Install and run focused native/backend, browser-return, pairing-form and isolated safety checks on an authorized device. Require explicit PASS text, not only shell exit code 0.
- Exercise the current launcher and real Surface UI with keyboard/gamepad and touch. Historical tests must be updated or explicitly excluded when the launcher changes.
- Verify live pairing/video/audio/controls, wake/timeout/cancel, overlays, background teardown and reconnection. Mark unavailable device cases “not tested”, not passed.
- Capture screenshots only from this artifact. No PIN, OAuth URL, account data or real console identifiers should appear in public screenshots.

### SteamOS / Linux

- Build the policy-only test target and native Qt frontend; run CTest.
- Run a headless startup check where supported and label it as such.
- Confirm the external Chiaki-ng CLI version and argv contract. Keep registration and streaming ownership explicit.
- Actual x86-64/SteamOS/Gaming Mode/controller/backend handoff requires a real target device; ARM64 proot compilation cannot fill that gate.

### Performance

- Record actual device sampling conditions and native metric definitions. A HUD implementation is not a benchmark result.
- No published “low latency”, fps, power, thermal or stability number without its measured run and limitations.
- If ADB/device sampling is unavailable, state it in prerelease notes and leave performance unverified.

### Credential and artifact safety

- Inspect staged files, source archives and artifact names for local IPs, live pairing codes, PSN account data, authorization URLs, tokens and raw logs.
- Exclude `.env`, `local.properties`, Android private data, `node_modules`, build caches and signing keys/passwords.
- Do not upload official Sony APKs, extracted official libraries, proprietary decompilation output or research credentials.
- Distinguish the deliberately pinned, licensed open-source backend from unrelated binary-analysis material.
- Scan before packaging and again against the final archive. Never print discovered secrets to CI logs while “checking” them.

## 2. Signing

Release signing is a maintainer-controlled operation. Store the release keystore outside the repository and source bundle; use a protected secret mechanism for CI or a secure local signing environment. Do not persist signing passwords in Gradle files, shell history, logs or release metadata. Avoid granting publication credentials to untrusted pull-request jobs.

Verify the final APK with Android build-tools `apksigner verify --verbose --print-certs`. Record the public signing-certificate fingerprint in release notes so users can check it. The public fingerprint is not the private key. Confirm whether the artifact can update earlier installs without a signing mismatch.

Only publish as a signed prerelease when release-key signing has actually happened and been verified. If the environment only produces a debug-signed artifact, either withhold public binary publication or explicitly name and label it `debug` with update/data-loss warnings.

## Source bundle

Every binary release must point to the exact corresponding sources, including build material and dependency revisions required by the applicable licenses. GitHub's automatic “Source code” ZIP/TAR for the root repository is **not sufficient by itself when Git submodules are used**.

Create a dedicated source bundle from a clean recursive checkout:

- Include the root source at the tagged commit.
- Expand the pinned [Momiji/Chiaki subtree](../vendor/momiji) and all native-build dependency submodules needed for the distributed backend, preserving license/notices and commit metadata in a manifest.
- Include the project build files, wrapper/configuration when present, modifications, native provenance/hash verification and rebuild instructions.
- Exclude signing secrets, machine-local configuration, credentials, test-user data, caches and unrelated official-app analysis material.
- Include a manifest of root/submodule commits and native binary hashes. State whether the native binary was rebuilt or reused from the verified upstream release; do not claim reproducibility that was not tested.
- Test archive extraction and instructions on a clean host where feasible; record unverified host/toolchain limitations.

The [native provenance section](Building.md#native-backend-provenance) identifies the current upstream artifact and fixed source. Keep source access available for the distributed binary, not just a moving branch link. This process documents obligations; it is not a substitute for legal review of dependencies or distribution arrangements.

## 3. Artifact assembly

Recommended names identify product, version, platform, architecture and signing class, for example:

```text
PsRift-0.3.0-preview.1-android-arm64-release.apk
PsRift-0.3.0-preview.1-linux-aarch64-launcher.tar.gz
PsRift-0.3.0-preview.1-source-with-submodules.tar.gz
SHA256SUMS
```

These are naming examples, **not existing downloads**. Do not name an ARM64 Linux launcher `SteamOS-x86_64` or imply it bundles Chiaki-ng. Keep test APKs separate and normally exclude them from user-facing releases.

Calculate SHA-256 from each final file **after signing and packaging**. Put the filenames and hashes in `SHA256SUMS`; verify them after downloading the uploaded assets. Release notes should contain:

- tag and exact commit;
- installed application version / application ID / architecture;
- signing class and public certificate fingerprint;
- summary from [CHANGELOG](../CHANGELOG.md);
- known issues, required console settings, browser compatibility and supported-device evidence;
- what was not tested, including audio/physical inputs/performance/SteamOS where applicable;
- backend provenance, source-bundle link, license notices and hashes;
- install/update/data-loss guidance.

## 4. GitHub publication

Start with a **draft prerelease**, review its asset list and notes, then publish explicitly. A possible maintainer command sequence is:

```sh
gh release create v0.3.0-preview.1 --draft --prerelease \
  --target EXACT_COMMIT --title 'PsRift 0.3.0-preview.1' \
  --notes-file reviewed-release-notes.md
gh release upload v0.3.0-preview.1 FINAL_ASSET_FILES SHA256SUMS
```

Replace placeholders with reviewed files and the actual commit. Confirm a tag/release does not already exist before creating it. Inspect uncertain network outcomes instead of blindly repeating a publication request. Avoid overwriting assets under an existing tag: changed binaries need a clearly identified new build/version and checksums.

Publishing requires explicit maintainer/user approval and suitable repository permissions. The current development authorization has not established permission to create/update workflow files; a token without `workflow` scope may reject those operations. **Do not claim GitHub Actions is deployed.** Local build/test scripts or an explicitly approved API/CLI publication can be used while workflow authorization is resolved. Additional permission does not remove the signing and evidence gates.

After upload, verify the public/draft release URL as appropriate, tag target, prerelease flag, asset names/sizes/download hashes and source-bundle availability. Only then report a published release. A successful `git push`, a local APK or a draft receipt alone is not a published GitHub Release.

## 5. Automation policy

Future CI should separate source/unit checks, Android build/instrumentation, Qt headless/policy checks, credential scanning, signing and publication. Restrict signing/publication to approved tags or protected environments; untrusted PRs run without release secrets. Pin/review action dependencies and retain sanitized test summaries.

Until an actual workflow and run URL exist, documentation must say **local validation** or **planned CI gate**. A green workflow that omits real-device tests is still not a hardware compatibility certificate.
