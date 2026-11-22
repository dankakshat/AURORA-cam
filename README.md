# Aurora Camera

Aurora is a Camera2-first Android photography application. This repository contains the implementation of the initial vertical slice: permission-gated live preview, rear/front camera selection, tap focus, zoom, JPEG still capture, MediaStore storage, an Aurora thumbnail gallery, and a dynamic Camera2 capability panel.

## Build

Open this folder in Android Studio Ladybug or newer with Android SDK Platform 35 installed, then run `app` on a physical Android 8.0+ device. A physical device is required for camera validation.

The debug APK was successfully built with JDK 17 and Android Studio. The supplied API 37 emulator installed Aurora, but its virtual Camera2 implementation rejected the preview request; Aurora now surfaces that condition rather than crashing. Physical-device camera validation remains pending.

## Honest scope

HDR, RAW/DNG, manual controls, video, computational processing, and editing are intentionally not exposed yet: they require hardware-aware capture pipelines and validation. The capability panel reports whether RAW and manual sensor support are actually advertised.
