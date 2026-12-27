# Rcvr Switch

An Android TV app that switches the TV to your receiver's HDMI port when someone plays music on it, so you see and hear the music without touching the TV remote. It can also turn the TV on for the music, and off again afterwards.

**[Watch it work](https://www.youtube.com/watch?v=KyI-2DTzobU)** (3½ minutes): music starts, and the TV turns on by itself.

## What it does

- **Switches the TV to your receiver** as soon as music starts
- **Goes back** to what was on before when the music ends, or when another HDMI device turns off
- **Turns the TV on** when music starts (optional, new)
- **Turns it off again** a minute after that music ends (optional, new)
- **Never interrupts a game:** choose your console's HDMI port, and you get a small message instead of a switch
- **Pauses the music** when you leave the receiver's screen
- **Ends the screensaver** when music starts (new)
- **Starts by itself** with the TV

It's for Android TV and Google TV only, not for phones or tablets.

## What it works with

It reacts to anything the receiver plays through BluOS: AirPlay, Spotify, TIDAL, Bluetooth, radio or music from the BluOS app. It works with receivers and players that use BluOS and send a picture to the TV by HDMI, such as the NAD T 778.

**Yamaha MusicCast receivers (experimental):** support follows Yamaha's published specification and has only been tested against a simulated receiver. If you have one, please [tell us how it works](https://github.com/yurymakarychev/rcvr-switcher/issues). There is no account, key or password, and nothing leaves your home network.

> Early version. It has been tried on one TV (Sony A80J, Android 12) with one receiver (NAD T 778). Not affiliated with NAD, Bluesound or Sony.

## Install

Get it from [Google Play](https://play.google.com/store/apps/details?id=com.averia.rcvrswitch). New versions appear there after Google has reviewed them.

If Google Play doesn't offer it on your TV yet, you can install it yourself:

1. On the TV, install a file downloader from Google Play, for example Downloader by AFTVnews.
2. In it, open this address: `https://github.com/yurymakarychev/rcvr-switcher/raw/main/download/rcvr-switch.apk`
3. When Android asks, allow the downloader to install unknown apps, then choose **Install**.
4. Afterwards, turn that permission off again.

This is version 2.24, for Android 8 or newer. Its SHA-256 is `b9e872bd81ff47a77c83f5c79e2c31729cb40eaed879d381435516e7dcc4f543`.

This copy doesn't update itself. To move to the one from Google Play, you may have to uninstall this one first and go through the setup again.

## Setup

The app guides you through it, in English or Russian:

1. **Choose your receiver.** The app finds BluOS players and Yamaha MusicCast receivers on your network.
2. **Choose the HDMI port** the receiver is connected to.
3. **Choose what should never be interrupted**, for example the port with a games console. While that device is on the screen, the TV doesn't switch: a small message appears and the music is paused.
4. **Allow "Display over other apps".** Android needs this so the app can switch the input while you watch something else, and show its message.
5. **Allow "Usage access" (recommended).** It lets the app see when a protected device is on the screen, pause the music when someone leaves the receiver's screen, and go back when the music ends. Without it, a protected device blocks switching whenever it is turned on.
6. **Try it.**

## Turning the TV on and off

Both options are on the app's main screen, and both are off until you choose them.

- **Turn on the TV when music starts**: the app then keeps the TV from falling into deep sleep, so it can hear the music. This uses more power while the TV is off, and any music on the receiver turns the TV on, at night too. The TV must stay on the network while it is off: on a Sony, choose **Settings > Network & Internet > Remote start > On (Powered on by apps)**. The receiver's picture appears a few seconds after the TV comes on, because the TV has to start first. If you turn the TV off while music is playing, that music doesn't turn it on again, unless it was paused for more than ten minutes.
- **Turn it off again a minute after that music ends** (appears once the first option is on). Only for music that turned the TV on, and only if nobody has used the TV for something else. A message appears for the last 15 seconds, and any button keeps the TV on. Android only lets a "device admin app" turn the screen off, so the TV asks you to allow that. While it is allowed, Android won't uninstall the app: turn this option off first. Not every TV supports it, and it needs Usage access.

## Good to know

- The TV switches as soon as music starts, resumes after a pause, or moves to another phone or computer.
- If the TV's screensaver is on, the app ends it. A TV that is turned off stays off, unless you turn on the option above.
- If you change the input back yourself, the TV stays there until someone starts music again.
- Sound from the receiver's own inputs, such as the TV or a games console, never counts as music.
- If the receiver is grouped with other rooms in BluOS or MusicCast, the app never pauses the music, because that would stop it in every room.
- After a TV restart, Android can take about a minute to start the app. If someone starts AirPlay during that minute, the TV switches as soon as the app is running.
- Music that was already playing when the TV was turned on doesn't switch the input. Music already playing when you finish setup or turn switching on does.
- When the music ends or the phone disconnects, the TV goes back to the app that was on the screen before, after about two seconds (about five with Yamaha). Until then the receiver may show the last song from its own queue. A pause doesn't count as the end. The TV stays on the receiver if a protected device is turned on (except on Sony TVs), or if another HDMI input was showing before. You can turn going back off in the app. It needs Usage access.
- When any other HDMI device that was on the screen turns off, the TV goes back to the receiver if music is playing, or was paused because of that device. Otherwise it goes back to the app that was on the screen before. This works for every HDMI device that reports being turned off, protected or not. A PlayStation 4 or 5 can keep its HDMI signal on for up to a minute after it is turned off, so the app also asks it over the home network and goes back within a few seconds. Other devices take as long as they keep their signal on. If yet another HDMI device is still on, the TV usually stays where it is, because someone may be watching it.
- Many TVs turn a console on when you choose its HDMI port, even for a moment. Except on Sony TVs, the app then protects the console, although you may have moved on to the receiver. Turn the console off, or press Home and start the music again.
- The app reads the player's status and, if you allow it, pauses the music. It never changes the player's settings.
- Turning the TV off doesn't pause the music.
- Pausing, going back, and protecting a device only while it is on the screen need Android 10 or newer.
- Android doesn't tell apps which HDMI port is showing, but Sony TVs do. On other TVs, if a protected device is on and you choose an HDMI port yourself, the app assumes it is the protected one. Press Home and start the music again to listen.
- On Sony TVs, changing from the receiver straight to another input also pauses the music.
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

To make the app bundle for Google Play, put Google's `bundletool.jar` in `bundletool/` in the tools folder and run `./bundle.sh /path/to/tools` after `build.sh`.

The first build creates your own signing key (`signing.p12` and `signing.pass`). Back both up and never publish them.

## Problems or questions

Email [ceo@averia.com](mailto:ceo@averia.com), or [open an issue](https://github.com/yurymakarychev/rcvr-switcher/issues) if it can be public.

## Privacy

The app collects no data. See the [privacy policy](PRIVACY.md).

## Licence

[MIT](LICENSE)
