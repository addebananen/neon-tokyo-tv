# Neon Remote, the phone's own app

What the TV plays, on the phone's lock screen: the film's picture or the video's thumbnail fills the card, with ten seconds back and on, pause, volume, and the remote. The remote itself is the page the box serves (web/remote), opened on the pad or on the keyboard with Paste.

The box's side is `PhoneCard.kt` and `PhoneRemoteServer.kt` (`/api/card`, `/api/art`, `/api/seek`, `/api/hello?ask=`), in Neon Tokyo OS only. Only a phone that is paired gets the card, and the phone never says its key before the box has proved that it is the same one.

- `android/`: a media notification. It comes by itself on the home Wi-Fi. The OS packs the APK, and the remote's page hands it out (Share, On your lock screen).
- `ios/`: a Live Activity. iOS lets an app put one up while it is open, or from a Shortcut ("Show the TV’s card", as an automation for the home Wi-Fi). Installed with Sideloadly and one's own Apple ID.

Both are tried on locked test phones by `.github/workflows/phone-card.yml`, against `web/test/remote-mock.py`; pictures on the branch `phone-screens`. `[phone-release]` in a commit message publishes both files as a pre-release.
