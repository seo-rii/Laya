# Testing CarPlay Audio

The normal app and widget builds retain their existing signing settings. To test on a device, use an App ID and provisioning profile approved for [CarPlay Audio](https://developer.apple.com/documentation/bundleresources/entitlements/com.apple.developer.carplay-audio). Keep the same App Group as the widget extension.

Generate the project as usual with XcodeGen. For the app target, set `LAYA_APP_ENTITLEMENTS` to `iosApp/CarPlay.entitlements` in the local build configuration or pass `LAYA_APP_ENTITLEMENTS=iosApp/CarPlay.entitlements` to xcodebuild.

1. Play a queue on the phone, pause halfway through a song and close the app. Launch Laya from CarPlay with the phone window closed. Select the current song and check that it resumes at the saved position.
2. Use Now Playing to pause, skip and resume. Open the phone app and verify that the same song and elapsed time are shown. Reorder the queue on the phone and check the list in the car.
3. Save a song on the phone. While the car stays connected, save its video with “Prefer music-only version” enabled and a different download format or export location. Check that the same song ID gets one refreshed row in Downloads and plays offline. Remove the download and verify that its row disappears.
4. Disconnect and reconnect CarPlay. Check that playback continues on the same player and that one Next command advances only one track.
5. With no queue or downloads, check the empty state. Launch the phone from a Home Screen quick action and confirm that its original action still runs.
