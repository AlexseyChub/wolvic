# XREAL Beam

This backend adds experimental XREAL Beam support to Wolvic's NoAPI build,
including 3DoF head tracking, Beam controller input, and immersive playback of
180/360-degree video.

## End-user build

End users should install the prebuilt APK from the project's Releases page.
They do not need Android Studio, GeckoView, or the XREAL SDK.

The current implementation targets the original XREAL Beam (`eva`) running
Android 11. It does not modify the device firmware or any system application.

## Building

The Beam video path requires a GeckoView build containing the Rockchip RGB
surface bridge. Set its path in the gitignored `user.properties` file:

```properties
beamGeckoViewAar=/absolute/path/to/geckoview-beam-arm64.aar
```

3DoF tracking requires the legacy NRSDK runtime used by the original Beam.
XREAL SDK 3.x is not API-compatible with this integration. Until XREAL provides
a compatible legacy SDK or redistribution permission, these components must be
supplied locally and must not be committed or attached to public releases.

Arrange an authorized copy of the runtime as follows:

```text
xreal-sdk/
  java/
    ai/nreal/...
    com/xreal/...
  jniLibs/
    arm64-v8a/
      libnr_api.so
      libnr_libusb.so
```

Then add the local directory to `user.properties`:

```properties
xrealSdkDir=/absolute/path/to/xreal-sdk
```

Build the Beam APK with:

```shell
./gradlew :app:assembleNoapiArm64GeckoGenericRelease
```

Do not commit `user.properties`, SDK binaries, signing keys, or generated APKs.

## Distribution and privacy

Only XREAL components explicitly permitted for redistribution may be included
in a release APK. Files extracted from a Beam system image must not be
published as SDK substitutes. A public binary release therefore remains blocked
until XREAL confirms the permitted legacy runtime distribution path.

Applications distributed with the XREAL SDK should include the disclosure
recommended by XREAL and link to the XREAL privacy policy. Wolvic's own MPL-2.0
license continues to apply to Wolvic source changes.

## Known scope

- XREAL Beam (`eva`), arm64, Android 11
- 3DoF head tracking
- Beam air-mouse and buttons
- Hardware AVC/HEVC video through the Rockchip surface bridge
- 2D, 180/360, and stereoscopic video projection modes

Other XREAL products and firmware versions require separate testing.
