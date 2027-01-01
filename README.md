<p align="center"><img src="screens/oneemulator-icon.png" width="96" height="96" alt="One Emulator icon"></p>

<h1 align="center">One Emulator</h1>

<p align="center"><b>Every classic console, on your phone.</b><br>A free Android app. No adverts, no tracking.</p>

<p align="center"><a href="https://torusapps.com/oneemulator/"><b>Download One Emulator APK</b></a> &nbsp;·&nbsp; <a href="https://torusapps.com/apps/">All Torus apps</a> &nbsp;·&nbsp; <a href="https://torusapps.com/oneemulator/privacy/">Privacy policy</a></p>

<p align="center"><img src="screens/oneemulator-opening.webp" width="200" alt="The opening"> <img src="screens/oneemulator-home.webp" width="200" alt="Home"> <img src="screens/oneemulator-game.webp" width="200" alt="A game's page"> <img src="screens/oneemulator-pause.webp" width="200" alt="The pause menu"></p>

## About One Emulator

One Emulator puts 26 classic systems in one app: NES, Super NES, Nintendo 64, Game Boy, Game Boy Color, Game Boy Advance, Nintendo DS, SG-1000, Master System, Game Gear, Mega Drive, Mega-CD, 32X, Dreamcast, PlayStation, PSP, PC Engine, Neo Geo Pocket, WonderSwan, arcade, Atari 2600, Atari 7800, Atari Lynx, Commodore 64, Amiga and ZX Spectrum. Choose the folder your games are in, and they appear with their names, years and covers, ready to play.

The game names and covers in these screens are original made-up examples.

### Playing

- **Twenty engines built in**, with nothing extra to install.
- **Instant resume:** leaving a game saves the moment, and Play carries on from exactly there.
- **Nine saved moments** for every game, each with a picture, and Undo.
- **Rewind** on most systems up to the PlayStation, and up to five times the speed.
- **Picture styles:** sharp, smooth, old TV, handheld screen or rounded, with a soft glow round the picture. Five ways to set out the two screens of Nintendo DS games.
- **Cheats** from a built-in list, or your own, on 23 of the systems.
- **The last 30 seconds**, saved as a video with sound.
- **PlayStation 2, Wii and 3DS** games are listed in the same library and open in [PSX2 Pro](https://torusapps.com/psx2pro/), [Wee Pro](https://torusapps.com/weepro/) and [3DS Pro](https://torusapps.com/3ds-pro/).

### Controls

- **Two touch pad styles:** clear glass, or realistic buttons in each console's own shape and colours.
- **Move, resize, hide or rapid-fire any button**, for one game or a whole system.
- **Any Bluetooth, USB or clip-on controller**, with a choice of what every button does.
- **Tilt and rumble** in games that suit them, and **play on a TV** by USB-C or by casting the screen.

### Your library

- **Reads games where they are:** folders on the phone, memory cards and network folders (SMB 2 and 3). Nothing in them is ever changed, and the app has no permission to read anything you haven't picked.
- **Knows every game:** a built-in catalogue of over 160,000 entries fills in names, years, publishers and genres with no internet needed.
- **Covers** come in once per game from the free libretro thumbnail library (only the game's name is sent), and can be switched off.
- **Three free games** to start with, and a home screen widget.

### Together, and safe

- **Play with another phone** over Wi-Fi or a hotspot. The second phone becomes player 2 and doesn't need the game.
- **Achievements** with a free RetroAchievements account. Off until you sign in.
- **Automatic copies of your saves**, one backup file for a new phone, and an optional app lock.
- **Eleven languages:** English, Simplified Chinese, Russian, French, German, Hindi, Brazilian Portuguese, Spanish, Indonesian, Turkish and Italian.

<p align="center"><img src="screens/oneemulator-games.webp" width="200" alt="Games"> <img src="screens/oneemulator-playing.webp" width="200" alt="Playing"> <img src="screens/oneemulator-real-buttons.webp" width="200" alt="Realistic buttons"> <img src="screens/oneemulator-together.webp" width="200" alt="Two phones"></p>

## Download the One Emulator APK

- **Official download:** [torusapps.com/oneemulator](https://torusapps.com/oneemulator/), with the app's screens, release notes and privacy X-ray.
- **From GitHub:** the APK is attached to each release on the [Releases page](https://github.com/CustomGPTer/oneemulator/releases).
- **Needs:** Android 10 or later, 64-bit ARM.
- **Updates:** Settings has a button that checks torusapps.com, and the free [Torus Apps](https://torusapps.com/torusapps/) app keeps every Torus app up to date.

## Use it within the law

One Emulator is for game files you have the right to use, such as games you made, free homebrew games shared by their makers, or copies you are allowed to make of games you own. It comes with no commercial games and no start-up (BIOS) files. See the [terms of use](https://torusapps.com/oneemulator/terms/#law).

## Privacy

| Adverts | Trackers | Internet access |
| :---: | :---: | :---: |
| None | None | Yes (covers, achievements if you sign in, updates, network folders, two-phone play) |

Full details: [privacy policy](https://torusapps.com/oneemulator/privacy/) and [terms of use](https://torusapps.com/oneemulator/terms/).

## Source code and licences

- Package: `uk.jj.oneemulator`
- Kotlin and Jetpack Compose, with its own game host in C++ (`app/src/main/cpp`) that runs libretro engines in a process of their own.
- Build: JDK 17 or 21, Android SDK 36, build tools 36.0.0, NDK 30.0.16248370 and CMake 3.22.1, then `./gradlew assembleRelease`. Without a `keys` folder the build isn't signed.
- Tests: `./gradlew testDebugUnitTest`, which also draws every screen into `app/build/shots`. Set `ONE_LANG=de` (or another language) to draw them in that language.
- Engines: prebuilt in `app/src/main/jniLibs`, rebuilt with `tools/build_engines.sh`, which fetches each engine at the exact revision used (`tools/engines.txt`) and applies `tools/patches`.
- Translations: `app/src/main/res/values-*/strings.xml`. Corrections are welcome.
- Licence: GNU General Public License v3 or later (see `LICENSE`).

Engines and data, each under its own licence:

- [FCEUmm](https://github.com/libretro/libretro-fceumm) (NES): GPL v2 or later
- [Snes9x](https://github.com/libretro/snes9x) (Super NES): Snes9x licence, non-commercial
- [Mupen64Plus-Next](https://github.com/libretro/mupen64plus-libretro-nx) with GLideN64 (Nintendo 64): GPL v2
- [mGBA](https://github.com/libretro/mgba) (Game Boy, Game Boy Color, Game Boy Advance): MPL 2.0
- [melonDS DS](https://github.com/JesseTG/melonds-ds) (Nintendo DS): GPL v3 or later
- [Genesis Plus GX](https://github.com/libretro/Genesis-Plus-GX) (Mega Drive, Mega-CD, Master System, Game Gear, SG-1000): own licence, non-commercial
- [PicoDrive](https://github.com/libretro/picodrive) (32X): own licence, non-commercial
- [Flycast](https://github.com/flyinghead/flycast) (Dreamcast): GPL v2
- [PCSX ReARMed](https://github.com/libretro/pcsx_rearmed) (PlayStation): GPL v2
- [PPSSPP](https://github.com/hrydgard/ppsspp) (PSP): GPL v2 or later
- [Beetle PCE Fast](https://github.com/libretro/beetle-pce-fast-libretro) (PC Engine), [Beetle NeoPop](https://github.com/libretro/beetle-ngp-libretro) (Neo Geo Pocket), [Beetle Cygne](https://github.com/libretro/beetle-wswan-libretro) (WonderSwan): GPL v2
- [FinalBurn Neo](https://github.com/libretro/FBNeo) (arcade): own licence, non-commercial
- [Stella 2014](https://github.com/libretro/stella2014-libretro) (Atari 2600) and [ProSystem](https://github.com/libretro/prosystem-libretro) (Atari 7800): GPL v2
- [Handy](https://github.com/libretro/libretro-handy) (Atari Lynx): zlib licence
- [VICE](https://github.com/libretro/vice-libretro) (Commodore 64) and [PUAE](https://github.com/libretro/libretro-uae) (Amiga): GPL v2
- [Fuse](https://github.com/libretro/fuse-libretro) (ZX Spectrum): GPL v3
- [rcheevos](https://github.com/RetroAchievements/rcheevos): MIT
- Game catalogue and cheat lists from [libretro-database](https://github.com/libretro/libretro-database): CC BY-SA 4.0
- Free games: Miniplanets by Javier Degirolmo (zlib), Geometrix by Antonio Niño Díaz (GPL v3 or later) and Jet Paco by The Mojon Twins (LGPL v3); licences and sources in `free-games`

Because some engines may not be used commercially, One Emulator is free, with nothing to buy. Names of games and machines belong to their owners and are only used to describe them. One Emulator isn't connected with any of them, or with RetroAchievements.

Developed by Jonathan Jackson. Questions: hello@torusapps.com
