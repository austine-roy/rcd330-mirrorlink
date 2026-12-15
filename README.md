# RCD330 MirrorLink for Android 17

**MirrorLink Lab worked on a phone without built-in MirrorLink.** We displayed a live phone screen and later confirmed Android Auto with audible playback on a Motorola Edge 60 Pro running Android 17, connected by USB to a MirrorLink-capable RCD330. The phone stayed unrooted.

The app supplies the phone side of the connection. The radio still needs a functioning MirrorLink mode. Android 17 alone does not guarantee compatibility. USB networking, manufacturer restrictions and receiver firmware can all affect the result.

[Android 17 setup](#android-17-setup) · [Using the apps](#using-the-apps) · [Troubleshooting](#troubleshooting) · [How we built it](#how-we-built-it) · [Build locally](#build-locally)

![The phone captures the screen and audio, a local USB network connects the devices, and the RCD330 displays the result](docs/connection.svg)

## Choose your version first

| Version | What you get | What to expect |
| --- | --- | --- |
| [Archived APK and checksum](https://github.com/austine-roy/rcd330-mirrorlink/releases/tag/working-audio) | The earlier binary used in car test 26 | Display and audio confirmed with an external computer-assisted setup and a three-minute session. The APK alone does not reproduce that setup. |
| [Current source](app/src/main) | Shizuku-assisted phone controls, optional touch, Maps and LG shortcuts | Build this version for the instructions below. The complete newer workflow has not been verified end to end on the radio. |

The archive tag contains the release record. We did not recover the exact historical source or a matched helper bundle. Building main creates a different APK. If your current installation works, keep it until you have a recovery plan.

## Android 17 setup

This walkthrough uses **main**. Set up and test while parked. The app is an experimental debug build. No driving approval is included, and the radio may suspend display or input while moving.

### 1. Gather the dependencies

| Item | When needed | Purpose |
| --- | --- | --- |
| Android 17 phone, USB data cable and MirrorLink-capable RCD330 | All car tests | Use the radio's data port. A charging-only cable cannot carry the display. |
| MirrorLink Lab | All modes | Build the current APK once on a computer using the [build instructions](#build-locally). |
| [Shizuku manager](https://github.com/RikkaApps/Shizuku/releases) | Current phone-side USB setup | The tested manager was 13.6.0. The app bundles 13.1.5 client libraries only. |
| Trusted Wi-Fi network and Wireless debugging | Phone-side preparation | The app checks these before starting the USB helper. The display travels over USB. |
| [Android SDK Platform Tools](https://developer.android.com/tools/releases/platform-tools) | Computer-assisted installation or Shizuku startup | Provides adb if wireless pairing fails. |
| Google Maps | Maps modes only | Install and open it once to finish its setup. |
| Android Auto and [Open Headunit](https://github.com/andreknieriem/open-headunit/releases) | Android Auto bridge only | Tested with Android Auto 17.8 and Open Headunit 3.5.0 in self mode. |
| Original LG MirrorDrive 1.2.1.2 | Optional legacy launcher only | Separate app with old Android requirements. Skip this for normal mirroring. |

No Samsung or LG phone software is needed for basic screen sharing. Leave the experimental device identity switch off. The old Xiaomi overlay is unrelated to this Android 17 setup.

### 2. Install the current build

1. Download the source from **Code → Download ZIP**, extract it and follow [Build locally](#build-locally) from the extracted directory.
2. Transfer `build/mirrorlink-lab.apk` to the phone. Open it using Files and review Android's installation prompt. If you temporarily allow installation from that source, turn the permission off afterward.
3. Open **MirrorLink Lab**. Check that **Start MirrorLink** and **Phone-only USB setup (Shizuku)** are visible. If the controls differ, check which version you installed.
4. Install Shizuku separately. Skip the optional receiver and navigation apps until basic screen sharing works.

If Android reports an incompatible signature, stop. A new build generates its own signing key. An update needs the original signing key, and uninstalling the existing app can erase its data.

### 3. Start Shizuku without root

1. Connect the phone to trusted Wi-Fi. In **Settings → About phone**, find **Build number** and tap it seven times if Developer options are hidden. Confirm the device unlock prompt.
2. Open **Settings → System → Developer options → Wireless debugging**. Menu locations vary by manufacturer. Enable it for the trusted network.
3. Open Shizuku, allow its pairing notification and select **Pairing**. In Wireless debugging, choose **Pair device with pairing code**. Enter the temporary code in Shizuku's notification. Keep the code private.
4. Return to Shizuku and tap **Start** under wireless debugging. Confirm the service is running. Repeat startup after a reboot.
5. If pairing fails, use the [Shizuku computer startup guide](https://shizuku.rikka.app/guide/setup/) with a trusted computer. In our Android 17 test, wireless pairing failed and computer-assisted startup worked. Fully laptop-free startup after reboot remains unverified.
6. In MirrorLink Lab, tap **Phone-only USB setup (Shizuku)** and authorize only this app. Use shell mode. Keep Wi-Fi and Wireless debugging enabled during this workflow.

### 4. Make the first connection

1. Keep the phone unlocked. Turn off **Until I stop** for a bounded three-minute trial. Leave the optional launcher switches off. Have the data cable ready.
2. Tap **Start MirrorLink**. If the first tap opens Shizuku, complete authorization, return and tap again.
3. Start with audio and touch unchecked. Tap **Continue** and select **Entire screen** in Android's sharing dialog. Full-screen sharing may expose messages and notifications. Close sensitive apps first.
4. Approve local network access when requested. Allow notifications so the session controls are visible. Wait for USB preparation. If the app reports a preparation error, resolve it before connecting.
5. Connect to the RCD330 USB data port and select **MirrorLink** on the radio. Choose the phone display entry if a list appears. Check that opening a harmless screen on the phone changes the image on the radio.
6. Tap **Stop session** before changing modes. Once video works, test audio and touch separately so a failure is easier to isolate.

**Share phone screen only** starts capture without automatic USB preparation. Use **Start MirrorLink** for the combined flow. **Prepare USB on this phone** is the separate setup control for an existing capture.

## Using the apps

![Three sharing choices with the corresponding MirrorLink Lab button names](docs/sharing.svg)

### Phone screen, audio and touch

- **Picture** — Rotate the phone to landscape before sharing. Use **Larger text / landscape setup** to open Android display settings if the controls are small.
- **Playback audio** — Select it in the sharing dialog and allow Android's audio permission. The app captures eligible playback. Test with ordinary media first. Protected content, voice prompts and apps that disable playback capture can remain silent.
- **Touch** — While idle, tap **Enable optional car touch**. In Accessibility, review and enable **MirrorLink USB touch**. Start full-screen sharing and select **Car taps and drags**. The service can perform gestures on your phone. Disable it when finished. Touch was not established by the archived audio test.

### Google Maps

Tap **Share Google Maps navigation** while idle and choose one of these modes.

| Choice | Android sharing selection | Result |
| --- | --- | --- |
| Maps single app | A single app → Maps | View only, with optional eligible audio. Android does not tell the bridge which app you picked. |
| Full phone display with Maps | Entire screen | Opens Maps with optional touch and audio. Switching apps also changes the shared image. |

For two shortcuts, enable **Head unit: Phone screen + Google Maps** while idle. Tap **Start MirrorLink** and share **Entire screen**. If the radio displays both entries, **Phone screen** opens Android Home and **Google Maps** opens Maps. Both use the same capture session. Shortcut visibility and direct switching remain unconfirmed on the RCD330.

### Android Auto through Open Headunit

1. Install Open Headunit separately and finish Android Auto setup. Follow [Google's headunit server instructions](https://developer.android.com/training/cars/testing/dhu) to enable Android Auto developer mode. This is separate from Android's system Developer options.
2. Use **Android Auto headunit server** to open settings. Choose **Start headunit server** in Android Auto's menu. The shortcut alone does not start it.
3. Return to MirrorLink Lab and tap **Mirror Android Auto screen**. Select playback audio if desired, approve full-screen sharing and let [Open Headunit](https://github.com/andreknieriem/open-headunit) open in self mode.
4. Connect the cable and select **MirrorLink** on the RCD330. Android Auto runs through the receiver on the phone. The radio sees the shared display.
5. When finished, tap **Stop session**, then separately choose **Stop headunit server** in Android Auto.

### Optional LG MirrorDrive launcher

**Open LG MirrorDrive** launches the separately installed app locally. **Add original LG MirrorDrive to head unit** requests an extra launcher during full-screen sharing. The bridge checks the package version, signer and public certificate metadata. The tested phone lacked LG's required MirrorLink CommonAPI service. Registration succeeded, but LG operation and the radio shortcut remain unverified. The launcher cannot transfer LG approval.

### End a session

Tap **Stop session**, stop any Android Auto headunit server you started, and confirm screen sharing has ended. Disconnect the cable. Restore Wireless debugging and Wi-Fi to their previous states. Disable optional Accessibility access and revoke Shizuku authorization if no longer needed. Keep device settings, pairing codes, keys, screenshots and diagnostic exports private.

## Troubleshooting

| Symptom | First check |
| --- | --- |
| No MirrorLink option on the radio | Check the receiver's model, firmware and menu. Installing the phone app cannot add receiver support. |
| Shizuku setup repeats | Verify it is running in shell mode, MirrorLink Lab is authorized and Wireless debugging is still active. |
| Phone charges but no connection | Try a known data cable and the receiver's data port. Skip hubs. Start a fresh session before reconnecting. |
| Device not supported | Check whether discovery, app listing or display launch was the last successful step. The message alone does not establish a certificate failure. |
| Frozen image | Check that Android is still sharing and that the timer has not expired. Stop and restart with fresh consent while parked. |
| Picture works but audio is silent | Confirm playback permission and source eligibility. Try another media app before diagnosing USB. |
| No touch | Verify full-screen capture, Accessibility and the sharing checkbox. Maps single-app capture is view only. |
| Display stops when moving | Respect the receiver restriction. Stop testing until parked. |

## How we built it

We separated connection, discovery, display and audio so each stage could be tested independently. Opening a network socket was only the first milestone.

1. **USB networking.** The app reserves an Ethernet interface before the helper starts USB NCM, which carries network packets over the cable. A local DHCP service assigns the radio an address. The helper checks for unintended internet sharing and ends the experiment if it detects an unsafe network state.
2. **Discovery and control.** The radio discovers the phone through SSDP multicast, reads the device description over HTTP and uses SOAP to request a client profile and app list. Early tests exposed chunked requests and listing compatibility issues. We added bounded decoding, profile merging, icons and app lifecycle handling.
3. **First visible image.** We served a generated 800 × 480 status screen over VNC/RFB. This proved that the receiver could render our pixels before we introduced live phone capture.
4. **Live capture.** Android MediaProjection supplies frames after the user grants consent. The server converts them to the receiver's negotiated pixel format and answers framebuffer requests. A response count can include repeated frames.
5. **Audio and input.** Eligible PCM playback travels in a separate RTP stream. Optional touch maps receiver coordinates back to Android gestures during full-display sharing. Each path has independent permissions and failure modes.

### What the car tests showed

| Test | Evidence |
| --- | --- |
| 22 | The receiver opened audio and display connections. Display negotiation ended before a complete frame. |
| 23 | A photo confirmed the generated status screen on the RCD330. |
| 24 | The live phone screen appeared, then stalled. |
| 25 | The server completed 738 frame responses with fresh phone images during the run. |
| 26 | Android Auto and audible playback were confirmed. The session recorded 458 display responses and 15,389 audio media packets, with intermittent fallback frames. |

These results apply to the tested combination. They do not establish universal Android 17 compatibility, uninterrupted playback or certified operation.

### Where to read the code

| Component | Source |
| --- | --- |
| Controls and consent | [MainActivity](app/src/main/java/dev/mirrorlink/lab/MainActivity.java) |
| Phone-side USB setup | [PhoneUsb](app/src/main/java/dev/mirrorlink/lab/PhoneUsb.java) and [USB helper](tools/UsbNetworkHelper.java) |
| Discovery and application selection | [DiscoveryServer](app/src/main/java/dev/mirrorlink/lab/DiscoveryServer.java) and [Protocol](app/src/main/java/dev/mirrorlink/lab/Protocol.java) |
| Capture and display | [PhoneCaptureService](app/src/main/java/dev/mirrorlink/lab/PhoneCaptureService.java) and [TestScreenServer](app/src/main/java/dev/mirrorlink/lab/TestScreenServer.java) |
| Audio and touch | [IdleRtpServer](app/src/main/java/dev/mirrorlink/lab/IdleRtpServer.java) and [UsbTouchService](app/src/main/java/dev/mirrorlink/lab/UsbTouchService.java) |

## Build locally

Use Python 3, a JDK with javac, and Android SDK Build Tools 36.0.0 with platforms/android-37.0/android.jar. Set JAVA_HOME and ANDROID_HOME if the macOS defaults do not apply.

```sh
python3 tools/build_usb_helper.py
python3 tools/build.py
```

The build creates build/mirrorlink-lab.apk and verifies its signature. A fresh checkout generates a local debug signing key. Android requires a matching signing key for updates to existing installations.

Run desktop tests with `python3 tools/test.py`. No phone is required to build. Device scripts require a local primary-device.json with serial, device and model fields. Keep it private. The legacy NCM overlay is Xiaomi-only and must stay off the Motorola.

See third_party for dependency notices and licenses. The bundled navigation certificate is a public test asset and grants no driving approval.

### Build and test notes

Use a full JDK with javac and keytool. The checked build used JDK 21. The helper must be built first because the APK packages its DEX file. Shizuku dependencies are stored under [third_party/shizuku](third_party/shizuku) and checked against recorded hashes. Optional asset regeneration scripts use Pillow, cryptography or lxml. They are unnecessary for a normal APK build.

**Known test failure** — The APK built and passed Android signature verification. The desktop suite stopped at DummyCertificateTest because the historical self-signed XML test certificate expired on November 19, 2026. This is separate from the APK signing key. The full suite remains unverified with that expired fixture.
