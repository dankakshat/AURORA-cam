# Known limitations

- This milestone outputs JPEG only; it does not claim RAW, HDR, Night, Portrait, manual controls, zero-shutter lag, video or AI processing.
- Preview, focus, zoom, MediaStore save and gallery behavior remain unverified on physical Android hardware.
- The debug APK builds successfully with JDK 17 and Android Studio. The API 37 emulator installs Aurora, but its virtual Camera2 service does not implement the preview request required by this app; Aurora reports that camera error instead of crashing.
- Physical-device validation is pending. A production readiness claim requires camera preview, focus, zoom and MediaStore capture verification on an actual Android device.
