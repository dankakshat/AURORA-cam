# Aurora Camera — Milestone 1 specification

The first release is a privacy-first, Camera2-based Android camera for Android 8.0+. The vertical slice is deliberately limited to features that can be functional and validated without a device-specific assumption: live preview, accessible rear/front selection, torch, JPEG capture, scoped-storage save, gallery discovery, and capability reconnaissance.

Every later control is gated by `CameraCapabilityManager`; a feature may appear only after both its Camera2 capability and its end-to-end implementation are verified.
