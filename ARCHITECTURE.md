# Architecture

`app` owns application wiring and the Compose UI. `camera/CameraEngine` owns Camera2 devices, sessions, preview and JPEG capture. `capabilities/CameraCapabilityManager` reads immutable Camera2 characteristics and supplies the feature matrix. Storage is mediated by MediaStore; no broad storage permission is requested.

Planned modules are `processing` (frame alignment/HDR/denoise), `raw` (RAW_SENSOR/DngCreator), `video`, `editor`, `data` (Room/preferences), and `native` (NDK only after a profiled need). Camera access remains isolated from UI and processing workers.
