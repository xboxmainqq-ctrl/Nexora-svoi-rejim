# NEXORA Client for Android

An Android launcher companion for the official Minecraft Bedrock app.

## Current MVP (0.1.0)

- NEXORA-branded dark-blue home screen.
- Launches the official Minecraft Bedrock app when it is installed.
- Lets the user select a `.mcpack` or `.mcaddon` file and hands it to Android/Minecraft for the normal import flow.
- Reserves an administration entry point for a future server-verified authentication flow.

## Important boundaries

This project does not contain, modify, or redistribute Minecraft. The user must install Minecraft Bedrock separately from an official store. The app does not bypass platform protections or grant server permissions. Administration actions must be authorized and validated by the NEXORA server.

The first version is a launcher companion, not a replacement Bedrock game client and not an in-game overlay. Custom in-game interfaces will be implemented through supported Bedrock resource packs/add-ons and server-side forms where possible.

## Build

Open this directory in Android Studio (JDK 17, Android SDK 35), or run:

```bash
gradle assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
