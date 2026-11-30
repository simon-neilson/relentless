# ADR 0005: Body photos are processed on the server, with a self-hosted model

- Status: accepted (the owner chose server processing, the front and side pair, and the AI check on 30 November 2026)
- Date: 30 November 2026
- Spec: §4.17 (FR-PHOTO-01 to FR-PHOTO-10), §6.2, §8.4, §8.5, §9.2, §9.4, §9.5, D28, D29

## Context

The owner wants body progress photos in the Log as "the reality" that catches contradictions in food logs, activity, scales and metrics. A photo must keep only what the health goals need (outline, shape, tone and definition), be normalised to a standard frame and pose, and be measured as accurately as possible. Accuracy comes from comparing one photo with another of the same pose, and tape measurements calibrate them to centimetres.

A photo of a body is the most sensitive thing the app holds. D25 kept food photos only briefly. Body photos have to be kept to be compared, so D28 makes them an exception.

## Decisions

1. **Processed on the server, in memory** (the owner's choice over processing on the phone). The original is held only for the request and never written anywhere. Only the processed image, grey with the background and the head removed, and its figures are stored, encrypted with the person's data key.
2. **A self-hosted model, not an outside service.** MediaPipe's Pose Landmarker (heavy, Apache 2.0), converted to ONNX and run with ONNX Runtime inside the API, gives 39 landmarks and a body mask. A guided filter against the photo places the outline's edge to a fraction of a pixel, which hosted segmentation and pose services don't. The model is committed in `backend/models` (28 MB, float16 weights) with its notice and `tool/body_photo_model.sh`, since this session can't publish releases.
3. **Relative measurement first** (D29). Widths and depths are fractions of the body's height in the same photo, so distance and zoom cancel out. Circumferences come from a front and side pair as ellipses, calibrated by tape measurements when there are any. A front and side pair is the default, prompted session. Back is optional.
4. **Refused only when it can't be compared.** Gallery photos get the same corrections. Clear reasons are given for no body, cut off, too far away, wrong pose, more than one person, blurred, too dark or washed out. Thresholds are loose, since a wrong refusal costs a photo that can't be retaken.
5. **Claude checks the processed image, never the original** (the owner's answer: yes to the check, no to sending originals anywhere). The `body_photo_check` task, Sonnet 5.5 at low effort, gives advice on clothing, stance, pose, camera angle and light. It doesn't block saving. Anthropic doesn't train on API data and deletes it within 30 days.
6. **Memory over speed.** Cloud Run gives the API 1 GiB. ONNX Runtime runs without graph optimisations or an arena (about 75 MB native instead of 140 MB, 0.1 s more per pass), the guided filter works only over the body's box, and photos are shrunk to 2400 px. One photo is processed at a time.

## Consequences

- About 0.5–1 s of server CPU per photo, and about 340 MB peak memory for a 2400 px photo in a bare JVM. If Cloud Run reports memory pressure, the owner decides whether to raise the service to 2 GiB.
- The image grows by about 30 MB.
- One Sonnet call per photo, a fraction of a cent each.
- Accuracy is validated on synthetic mannequin renders only. Real photos may need the refusal thresholds tuned.
- Zero knowledge (FR-PHOTO-10, Later): processing needs the plain photo on the server for a moment. Under a zero-knowledge model the phone would encrypt the processed image and figures with a key only it holds, and the server would keep only ciphertext. The coach's view of images would then need the phone to hand them over per request.
