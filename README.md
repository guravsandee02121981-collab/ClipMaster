# ClipMaster

ClipMaster is an Android starter app for making short clips from videos you have permission to edit.

## Included in this starter
- Import a video from device storage using Android's document picker
- Preview the selected video
- Mark clip start and end points
- Export an MP4 clip to Movies/ClipMaster (cuts are limited by source keyframes; device codec support may vary)
- Open a YouTube URL in the official YouTube app or browser

## Planned next features
- Automatic speech-to-text captions with editable subtitle timing
- AI-assisted highlight suggestions
- Aspect-ratio presets (9:16, 1:1, 16:9)
- More robust trimming and export progress/error handling

## YouTube and copyright
YouTube links open using official playback. The app does not download YouTube videos or bypass protected streams. Only import and edit videos you own or are licensed to use.

## Build
Open this repository in Android Studio with JDK 17, Android Gradle Plugin 8.7.3 and Gradle 8.9, or run:

```bash
gradle assembleDebug
```

A GitHub Actions workflow builds and uploads a debug APK artifact on pushes and manual workflow runs.

## Status
This is an early starter build. Automatic captions and AI highlight suggestions are not implemented yet.


## OpenRouter AI highlight analysis (backend required)

The Android app can send a locally selected video to a separately hosted ClipMaster backend. The backend calls OpenRouter's Responses API with video input and returns timestamped highlight suggestions. The app never contains the OpenRouter secret.

### Deploy the backend

1. Deploy the `ai-backend` folder as a Node.js web service (the included `render.yaml` is a deployment blueprint).
2. Set `OPENROUTER_API_KEY` in the hosting provider's private environment/secrets settings. Never commit the real key or put it in the Android app.
3. Set `OPENROUTER_MODEL` to a model that currently supports video input on OpenRouter. Check the model's input modalities before selecting it.
4. After deployment, open the service's `/health` URL. It should return JSON with `ok: true`.
5. Copy the service URL ending in `/analyze` into ClipMaster's AI backend URL field.

The backend currently accepts MP4, MOV, WEBM, and MPEG uploads up to 25 MB. Larger videos should be shortened or compressed before upload. Video analysis is an online service and may incur OpenRouter/provider charges; check current model pricing and obtain an adult's help before enabling paid billing.

### Privacy and safety

Videos selected for AI analysis are uploaded to the configured backend and forwarded to the selected OpenRouter model. Only upload videos you have permission to share. The backend does not intentionally save uploaded video files, but the hosting provider and AI provider may process request data under their own policies. Configure access controls and review provider retention/privacy terms before using personal or sensitive footage.

### OpenRouter references

- Video input guide: https://openrouter.ai/docs/guides/overview/multimodal/videos
- Model list with video input: https://openrouter.ai/api/v1/models?input_modalities=video
