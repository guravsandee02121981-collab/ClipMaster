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
