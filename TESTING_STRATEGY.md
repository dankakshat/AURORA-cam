# Testing strategy

## Current validation

The debug build completed successfully in Android Studio using JDK 17. The API 37 emulator installed Aurora, but its virtual Camera2 implementation rejected `TEMPLATE_PREVIEW`; this is now handled as an in-app error state. The app still requires physical-device validation for real camera behavior.

## Physical-device acceptance

1. Launch and allow camera access; verify preview starts and rotates without a crash.
2. Capture an image; verify it appears in `Pictures/Aurora` and the Gallery tab.
3. Toggle torch and switch accessible cameras; verify unsupported hardware produces no false UI.
4. Open Tools and record model, Android release, Camera2 IDs and reported capabilities.

The next test suite will unit-test exposure formatting, capability parsing, and capture-state transitions; integration tests will cover session recovery, ImageReader lifecycle, MediaStore writes and DNG generation.
