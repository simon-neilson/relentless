# Models

Models the API runs for body progress photos (SPEC §4.17). Nothing here is user data.

## pose_landmarks_heavy.onnx

MediaPipe's Pose Landmarker (heavy) landmark model: 33 body landmarks plus 6 auxiliary points and a
body segmentation mask, from a 256 × 256 crop.

- Source: `pose_landmarks_detector.tflite` inside
  `https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_heavy/float16/latest/pose_landmarker_heavy.task`
- Converted from TFLite to ONNX (opset 17) with tf2onnx, then its weights stored as float16 with a
  Cast to float32 in front of each, which halves the file. Outputs match the converted float32 model
  to within float16 rounding. Nothing else is changed.
- Recreate it with [`tool/body_photo_model.sh`](../../tool/body_photo_model.sh). `OnnxPoseLandmarkerTest`
  checks the file's SHA-256, so a changed model is a deliberate change.
- Model card: https://storage.googleapis.com/mediapipe-assets/Model%20Card%20BlazePose%20GHUM%203D.pdf

Copyright Google LLC. Licensed under the Apache License, Version 2.0
(https://www.apache.org/licenses/LICENSE-2.0). The model is distributed unmodified apart from the
format conversion described above.
