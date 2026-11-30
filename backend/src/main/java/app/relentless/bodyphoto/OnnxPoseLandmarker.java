package app.relentless.bodyphoto;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import java.nio.FloatBuffer;
import java.util.Map;

/**
 * MediaPipe's pose landmark model (heavy), converted to ONNX, run with ONNX Runtime on the server's
 * CPU. Nothing leaves the process (FR-PHOTO-03). Open one for a photo and close it after, so the
 * model's memory is only held while a photo is being processed.
 */
final class OnnxPoseLandmarker implements PoseLandmarker {

    private static final int VALUES_PER_LANDMARK = 5;

    private final OrtEnvironment env;
    private final OrtSession session;
    private final String input;

    OnnxPoseLandmarker(String modelPath) throws OrtException {
        env = OrtEnvironment.getEnvironment();
        try (OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
            // Cloud Run gives the service one vCPU; more threads would only contend.
            options.setIntraOpNumThreads(1);
            options.setInterOpNumThreads(1);
            // Memory over speed: the service has 1 GiB in all. Graph optimisations double the model's
            // native footprint (about 140 MB against 75 MB) to halve a 0.1 s run, and an arena keeps
            // what a run used.
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.NO_OPT);
            options.setCPUArenaAllocator(false);
            options.setMemoryPatternOptimization(false);
            session = env.createSession(modelPath, options);
        }
        input = session.getInputNames().iterator().next();
    }

    @Override
    public Detection detect(float[] rgb) {
        if (rgb.length != SIZE * SIZE * 3) {
            throw new IllegalArgumentException("A crop is " + SIZE + " × " + SIZE + " RGB");
        }
        try (OnnxTensor tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(rgb), new long[] {1, SIZE, SIZE, 3});
                OrtSession.Result result = session.run(Map.of(input, tensor))) {
            float[] landmarks = floats(result, "Identity");
            float presence = floats(result, "Identity_1")[0];
            float[] mask = floats(result, "Identity_2");
            float[] x = new float[LANDMARKS];
            float[] y = new float[LANDMARKS];
            float[] visibility = new float[LANDMARKS];
            for (int i = 0; i < LANDMARKS; i++) {
                x[i] = landmarks[i * VALUES_PER_LANDMARK];
                y[i] = landmarks[i * VALUES_PER_LANDMARK + 1];
                visibility[i] = landmarks[i * VALUES_PER_LANDMARK + 3];
            }
            return new Detection(x, y, visibility, presence, mask);
        } catch (OrtException e) {
            throw new IllegalStateException("The pose model failed", e);
        }
    }

    private static float[] floats(OrtSession.Result result, String name) throws OrtException {
        OnnxTensor tensor = (OnnxTensor) result.get(name).orElseThrow(() -> new IllegalStateException("No " + name));
        FloatBuffer buffer = tensor.getFloatBuffer();
        float[] out = new float[buffer.remaining()];
        buffer.get(out);
        return out;
    }

    @Override
    public void close() {
        try {
            session.close();
        } catch (OrtException e) {
            throw new IllegalStateException("Can't close the pose model", e);
        }
    }
}
