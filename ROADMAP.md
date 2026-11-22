# Roadmap

## Milestone 1 — working vertical slice (implementation in progress; not device-validated)

- [x] Runtime camera permission and recoverable denial state
- [x] Camera2 preview/session implementation, camera switching, torch, tap focus and zoom
- [x] JPEG ImageReader/MediaStore implementation and Aurora-only thumbnail gallery
- [x] Dynamic Camera2 capability report
- [x] Debug APK build
- [ ] Physical-device validation

## Milestone 2 — Pro capture

Manual ISO/shutter/focus/WB, metering, RAW_SENSOR+DNG, metadata persistence, overlays, and hardware-gated control surfaces.

## Milestone 3 — Computational stills

YUV multi-frame infrastructure, timestamped ring buffer, alignment/motion rejection, measured HDR, and night capture.

## Milestone 4 — video and editor

Capability-filtered video profiles followed by non-destructive editing and export.
