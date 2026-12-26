# Rcvr Switch

An Android TV app that switches the TV to your receiver's HDMI port when someone starts AirPlay to it, so you see and hear the music without touching the TV remote.

It works with receivers and players that use BluOS, such as the NAD T 778. There is no account, key or password, and nothing leaves your home network.

> Early version. It has been tried on one TV (Sony A80J, Android 12) with one receiver (NAD T 778). Not affiliated with NAD, Bluesound or Sony.

## Setup

The app guides you through it, in English or Russian:

1. **Choose your receiver.** The app finds BluOS players on your network.
2. **Choose the HDMI port** the receiver is connected to.
3. **Choose what should never be interrupted**, for example the port with a games console. While that device is on, the TV doesn't switch and a small message appears instead.
4. **Allow "Display over other apps".** Android needs this so the app can switch the input while you watch something else, and show its message.
5. **Try it.**

## Good to know

- The app checks the player every 2 seconds while the TV is on.
- It switches once per stream. The stream must stop for about 10 seconds before the next one counts as new, so changing the input back yourself is respected.
- Music that was already playing when the TV was turned on doesn't switch the input. Music already playing when you finish setup or turn switching on does.
- When the music ends, the TV stays on the receiver's input. Open any app to go back.
- The app only reads the player's status. It never changes the player's settings.
- Some devices report "on" even when they are off. The setup screen shows the live state, so you can check before protecting a port.

## Building

The build uses plain Java and the Android command-line tools, without Gradle. `build.sh` is written for macOS and expects a tools folder with:

| Folder | Contents |
| --- | --- |
| `jdk/` | one JDK (17 or newer) |
| `bt/` | one version of the Android build tools |
| `pf34/android-34/` | the Android 14 platform (`android.jar`) |

```bash
./build.sh /path/to/tools
```

This runs the tests and creates `rcvr-switch.apk`. Add a player's address as a second argument to also read its live status.

To install it on a TV with network debugging turned on:

```bash
adb install --user 0 rcvr-switch.apk
```

`--user 0` matters on TVs with more than one profile. Without it the app is installed for every profile, and the TV's settings page may save the "Display over other apps" permission for the wrong one.

The first build creates your own signing key (`signing.p12` and `signing.pass`). Back both up and never publish them.

## Licence

[MIT](LICENSE)
