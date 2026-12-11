# Funker-Opt source handoff

This is the complete Android project source, continued from the uploaded source archive.

## Rebuild pass 0.9.1
- Kept the 20 palettes in one canonical `FunkerThemes.kt` source.
- Moved the shared preference name, selected index, theme persistence, and theme picker dialog into `FunkerThemes`.
- Updated both `ModsLibraryActivity` and `PythonEngineActivity` to use the same picker and selected palette.
- Added a project-integrity test for theme count/uniqueness, shared picker usage, launcher declaration, and CI SDK setup.
- Updated GitHub Actions to install Android SDK platform 36 and build-tools 36.0.0 explicitly.
- Updated the CI artifact name and app version to 0.9.1 (versionCode 12).
- Kept the embedded `fnf2.py` engine and existing app screens intact.

## Validation performed in this environment
- ZIP integrity checked.
- Embedded Python source syntax smoke test passed.
- Project integrity test passed.
- Android Gradle compilation and APK installation were not run: this environment has Java but no Gradle installation or Android SDK build environment.

## Next verification
Push this source to GitHub and wait for the `Android Debug APK` workflow. Install only the APK artifact from a successful run.

## 0.9.2
- Apply now writes a new `<mod>_opt` folder; the source mod is only read.
- No output is created when there is nothing to change.
- Not compiled locally; verify with GitHub Actions and on device.
