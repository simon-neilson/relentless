#!/usr/bin/env bash
# Recreates backend/models/pose_landmarks_heavy.onnx from MediaPipe's published Pose Landmarker
# (heavy), as backend/models/NOTICE.md describes. Needs python3 and network access to
# storage.googleapis.com and PyPI. Prints the SHA-256 to compare with OnnxPoseLandmarkerTest.
# Usage: tool/body_photo_model.sh
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
cd "$WORK"

curl -fsSL -o pose.task \
  https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_heavy/float16/latest/pose_landmarker_heavy.task
# A .task file is a zip of the detector and the landmark model.
python3 -c "import zipfile; zipfile.ZipFile('pose.task').extract('pose_landmarks_detector.tflite')"

python3 -m venv venv
./venv/bin/pip install -q tf2onnx tensorflow-cpu onnx onnxruntime numpy
./venv/bin/python -m tf2onnx.convert --tflite pose_landmarks_detector.tflite \
  --output pose_landmarks_heavy_f32.onnx --opset 17

# Weights as float16, each with a Cast back to float32, so the file is half the size.
./venv/bin/python - <<'PY'
import numpy as np, onnx, onnxruntime as ort
from onnx import TensorProto, helper, numpy_helper

m = onnx.load("pose_landmarks_heavy_f32.onnx")
g = m.graph
halves, casts = [], []
for init in list(g.initializer):
    if init.data_type != TensorProto.FLOAT:
        continue
    a = numpy_helper.to_array(init)
    if a.size >= 256 and np.abs(a).max() < 60000:
        h = numpy_helper.from_array(a.astype(np.float16), init.name + "__fp16")
        halves.append(h)
        casts.append(helper.make_node("Cast", [h.name], [init.name], to=TensorProto.FLOAT, name=init.name + "__cast"))
        g.initializer.remove(init)
g.initializer.extend(halves)
nodes = list(g.node)
del g.node[:]
g.node.extend(casts + nodes)
onnx.checker.check_model(m)
onnx.save(m, "pose_landmarks_heavy.onnx")

x = np.random.default_rng(0).random((1, 256, 256, 3), dtype=np.float32)
name = ort.InferenceSession("pose_landmarks_heavy.onnx").get_inputs()[0].name
a = ort.InferenceSession("pose_landmarks_heavy_f32.onnx").run(None, {name: x})
b = ort.InferenceSession("pose_landmarks_heavy.onnx").run(None, {name: x})
for p, q in zip(a, b):
    print(p.shape, "largest difference", float(np.abs(p - q).max()))
PY

cp pose_landmarks_heavy.onnx "$ROOT/backend/models/pose_landmarks_heavy.onnx"
sha256sum "$ROOT/backend/models/pose_landmarks_heavy.onnx"
