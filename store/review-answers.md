# Answers for Google Play's forms

The questions in Play Console may be worded differently. Check each answer before you submit it.

| Question | Answer |
| --- | --- |
| Category | Tools |
| Price | Free |
| Ads | No |
| In-app purchases | No |
| Target audience | 18 and over |
| Data collected or shared (Data safety) | None |
| Sign-in needed for review | No, but the reviewer needs a BluOS player or a Yamaha MusicCast receiver. See "Note for the reviewer" |
| Privacy policy | https://github.com/yurymakarychev/rcvr-switcher/blob/main/PRIVACY.md |
| Contact email shown to users | ceo@averia.com |
| Demo video | https://youtube.com/shorts/Wy5XgmyWfY0 |
| Release type | Android TV |

## Foreground service: "special use"

Rcvr Switch watches the user's own audio player on the home network and switches the TV's HDMI input as soon as someone starts music on it. Music can start at any time from a phone or computer, while the user is watching something else on the TV, so the app must be running at that moment. If the system stopped or delayed it, the TV would stay on the wrong input and the user would hear no music. No other foreground service type describes this: the app plays no media itself and transfers no user data. The user turns it on at the end of setup and can turn it off with one switch in the app.

## Display over other apps

Needed so that Android lets the app switch the TV input while another app is open. The app also shows one short message, in a corner, for 8 seconds, when it doesn't switch because a device the user protected is on the screen. The message can't be selected and doesn't block the remote. If the user chose to have the TV turned off after the music, another message announces that for 15 seconds, and any button on the remote cancels it. Neither contains ads.

## Usage access

Optional. The app reads which app came to or left the screen for three features the user can see: pausing the music when they leave the receiver's screen, going back to the app they were using when the music ends or another HDMI device turns off, and protecting a device only while it is on the screen. Apart from the name of the app that shows HDMI inputs, this is not saved, and none of it leaves the TV.

## Device admin

Optional and off by default. The only policy the app asks for is "force-lock", which Android requires for turning the screen off. It is used for one feature: if music turned the TV on, the TV is turned off again a minute after that music ends, unless someone uses the TV. The user turns this on with a switch in the app and confirms it on Android's own page. Turning the switch off gives the permission back.

## Keeping the TV awake (wake lock)

Only if the user turns on "Turn on the TV when music starts", after a page that explains the higher power use. While the TV is off, the app then keeps it from falling into deep sleep, so it notices when music starts.

## Note for the reviewer

The app needs a BluOS audio player (for example from NAD or Bluesound) or a Yamaha MusicCast receiver on the same network, connected to the TV by HDMI. Without one, setup stops at "Choose your receiver". The video shows the complete flow.

## Video

Published: https://youtube.com/shorts/Wy5XgmyWfY0

It should show these steps:

Film the TV and the phone together, without other people or private information in view.

1. Open Rcvr Switch. Show that "Switch when music starts" is on.
2. Press Home and open another app.
3. On the phone, start AirPlay to the receiver. The TV switches to it.
4. Press Home. The music pauses.
5. Show the games console on the screen, then start AirPlay. The message appears and the game stays on the screen.
6. Open Rcvr Switch and turn "Switch when music starts" off.

Paste the link into the form.
