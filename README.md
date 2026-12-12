<p align="center">
  <img src="assets/logo.png" width="100" alt="DP Player flame logo">
</p>
<h1 align="center">DP Player for Android</h1>
<p align="center"><strong>Move the controls where your thumb can reach them.</strong><br>
Play local videos and music, browse network shares and adjust playback speed with one hand.</p>
<p align="center">Android 7.0+ &nbsp; &middot; &nbsp; Version 3.0.0 &nbsp; &middot; &nbsp; <a href="#gesture-guide">Gesture guide</a> &nbsp; &middot; &nbsp; <a href="https://github.com/Panchal-dev/DPPlayer-Android/issues/new">Report a bug</a></p>

![Landscape control editor with the Lock button selected and size, opacity and position controls open](assets/editor.png)

## Make the player yours

Search for **Customize** in Settings. Select a button and drag it into place, or use the arrows for small adjustments. Set its size and opacity, collapse the tools to check the full layout, then save.

## Gesture guide

| Action | What happens |
| --- | --- |
| Tap the video | Shows playback controls. They fade after three seconds of inactivity by default during playback. |
| Press and hold | Temporarily changes playback speed. Slide sideways to choose a speed. |
| Hold still | The speed bar folds into a small indicator. Slide again to reopen it. |
| Pinch | Zooms the video. |
| Swipe vertically | Adjusts brightness or volume according to the side of the screen. |

| Slide to set the speed | Hold to keep watching |
| :---: | :---: |
| ![Speed selector showing 2x](assets/speed.png) | ![Compact 2x playback indicator](assets/compact.png) |

## Everyday playback

![DP Player showing playback controls on a generated timing clip](assets/playback.png)

- Resume a recent video from its saved position or browse folders and playlists.
- Switch audio tracks, adjust subtitle styling and use picture-in-picture.
- Open HTTP and RTSP streams or browse SMB, FTP and WebDAV shares.

Screenshots show the Android app using a generated test clip. The timer is part of the clip.

## Feedback

[Open an issue](https://github.com/Panchal-dev/DPPlayer-Android/issues/new) with your Android version, the media format and steps to reproduce the problem. Use a public sample. Keep private media, credentials, server addresses and unedited logs out of public reports.

## Build the Android app

Use JDK 17 and Android SDK 36. Configure the SDK in Android Studio or set ANDROID_HOME. From the repository root run the following commands, using gradlew.bat on Windows.

~~~sh
./gradlew testDebugUnitTest
./gradlew :app:assembleDebug -PsingleAbi=arm64-v8a
~~~

Find the APK under app/build/outputs/apk/debug. Local builds use a debug key unless you configure release signing. Keep signing files and passwords outside version control.

The app module hosts navigation. Core modules handle playback, networking, storage, shared UI and models. Feature modules contain the library, player, settings and playlists.

See [third-party notices](NOTICE.md) for dependency credits and licenses.
