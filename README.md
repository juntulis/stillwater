# Stillwater

An unofficial Android port of [Zen Browser](https://zen-browser.app), based on its open source code.

[Lietuviškai](README.lt.md)

<p align="center"><img src="docs/screenshots/unfolded-tabs.png" width="600" alt="Stillwater on an unfolded phone: tabs on the left, a page on the right"></p>

I use Zen on my computer and wanted the same workspaces and tabs on my phone. Zen has no Android version, but its code is open, so I started bringing it to the phone myself. It got far enough that others might want to try it.

> Stillwater is not affiliated with or endorsed by Zen Browser, and is not officially associated with Mozilla or its products.

## What it does

- **Your Zen workspaces on the phone.** Open tabs, pinned tabs, folders and Essentials come over through Firefox Sync. If you let it, changes you make on the phone go back to the computer.
- **It looks and works like Zen.** Workspace themes, Split View with up to four pages, Glance, compact mode, the same three layouts.
- **It runs on Gecko**, the engine of Firefox and Zen, so uBlock Origin and other add-ons work.
- **Your passwords, bookmarks and history** from the same Mozilla account are there too. The phone only reads them.
- Page translation on the phone itself, picture-in-picture, downloads.
- On a foldable or a tablet the sidebar stands next to the page. On a normal phone it slides over it: swipe right anywhere on the page to bring it out.

<p align="center">
  <img src="docs/screenshots/folded-page.png" width="250" alt="A page on a normal phone">
  <img src="docs/screenshots/folded-sidebar.png" width="250" alt="The sidebar with a workspace">
  <img src="docs/screenshots/folded-settings.png" width="250" alt="Appearance settings">
</p>

<p align="center"><img src="docs/screenshots/unfolded-split.png" width="600" alt="Two pages side by side in Split View"></p>

## What it's built from

Zen for the computer is open source: [zen-browser/desktop](https://github.com/zen-browser/desktop), under the Mozilla Public License 2.0. That code is the base for Stillwater, but it can't simply be compiled for Android. It is built on top of the interface of desktop Firefox, which doesn't exist on a phone. So the parts are brought over one by one into an Android app written in Kotlin:

- **Taken from Zen's code:** how the colors of workspace themes are worked out.
- **Written anew, following Zen's code:** workspaces, folders, Essentials, Split View, Glance, the settings and the format of synced tabs.
- **From Mozilla:** the engine, the official Gecko build for Android.
- **From [Sideraven](https://github.com/Dweep4269/sideraven),** another open source project: the start of the encryption and sync code.

Zen's developers didn't make this app, so please report its problems here and not to them.

## Before you install it

This is an early alpha. Please read these first:

- **A sync bug could close or change tabs on your computer.** Sending changes is off until you turn it on. Back up your Zen profile before you do, or try it with a spare Mozilla account.
- **Sync may stop working one day.** Signing in uses the public client ID of Mozilla's sample browser, because the project doesn't have its own yet. If Mozilla turns it off, sync stops until there is a new version. Your tabs stay where they are.
- **Update it.** The engine is inside the app, so security fixes only come with a new version of Stillwater.
- The app is in English, or in Lithuanian if that's your phone's language. The pictures show it in Lithuanian.
- Private tabs and site notifications aren't there yet. Workspaces and folders you change on the phone stay on the phone.

## Installing

You need Android 8 or newer and a 64-bit ARM phone, which is nearly every phone from recent years.

1. Download the APK from [Releases](../../releases) and open it.
2. Android will ask whether to allow installing from this source. Allow it.

It isn't on Google Play.

## Getting your tabs from Zen

On the computer:

1. Sign in to your Mozilla account in Zen and turn on sync.
2. Open `about:config` and set `services.sync.engine.spaces` to `true`. That syncs workspaces, pinned tabs and Essentials.
3. If you want ordinary open tabs as well, set `zen.spaces-sync.normal-tabs` to `true`, and tick "Settings" in the list of what to sync. Without it the phone can't tell whether it may change those tabs, so it only shows them.

On the phone:

1. Open the sidebar and tap the gear at the bottom.
2. On the first page, **General**, tap **Sign in…**. Your account needs a Mozilla password: signing in with Google alone doesn't unlock synced data.
3. Your workspaces show up in a moment.

To send changes from the phone, go to **Sync settings…** and turn on **Send changes**. You will first see what is going to change on the computer. Zen usually picks changes up within ten minutes, or at once if you press "Sync Now".

## Privacy

There is no server of mine, no statistics and no crash reports. Synced data is encrypted on your devices and travels only between them and Mozilla. The details are in [legal/privacy.md](legal/privacy.md).

## If something breaks

Open an issue and say which phone and Android version you have and what you did just before. Leave out addresses and screenshots you wouldn't want everyone to see. I work on this in my spare time, so an answer may take a while.

## Building it yourself

You need JDK 21 and the Android SDK with the `android-37.2` platform.

```
./gradlew :app:assembleDebug
./gradlew :sync:test :app:testDebugUnitTest :app:lintDebug
```

How the code is organised and how sync works: [docs/PROJEKTAS.md](docs/PROJEKTAS.md) (in Lithuanian).

## Thanks

To [Zen](https://github.com/zen-browser/desktop), for the browser itself and for keeping its code open. To [Sideraven](https://github.com/Dweep4269/sideraven) and [Z-Sync](https://github.com/Kjell6/Tara-Browser), where the encryption and sync code started. To Mozilla for Gecko, and to [Ionicons](https://github.com/ionic-team/ionicons) for the workspace icons. Much of the code was written with the help of Claude.

The code is under the [Mozilla Public License 2.0](LICENSE). Everything borrowed is listed in [legal/licenses.md](legal/licenses.md), and the photos in the screenshots in [CREDITS.md](docs/screenshots/CREDITS.md).
