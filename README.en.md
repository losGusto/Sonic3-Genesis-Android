# 🦔 Sonic 3 Genesis Android

**Play Sonic 3 (and any Mega Drive / Genesis game) on your Android phone**, with a polished UI, editable on-screen controls, save states, rewind, cheats and lots of screen effects.

> 🇧🇷 Versão em português: [README.md](README.md)

> ⚠️ **No game is included.** You use **your own ROM**, dumped from a cartridge you own. See [About ROMs](#-about-roms).

## 😮 Don't worry, it's easy

The only "hard" part is **building the app (APK)** once, and GitHub does it for you for free. No Android Studio, no computer needed.

**Quick version:**

1. **Fork** this repository.
2. **Actions → "Compilar APK e publicar release" → Run workflow.**
3. **Download the `.apk`** from the **Releases** tab, install it, pick your ROM and tap **JOGAR** (Play).

## ✨ Features

- **Simple home screen:** one button. *ESCOLHER ROM* (pick ROM) becomes *▶ JOGAR* (play). Tap to play, **long-press** to swap or delete the ROM. A *Continuar de onde parei* (resume) button appears when an auto-state exists.
- ROMs: `.md .bin .gen .smd .zip`. Works with every Sonic 3 version (Sonic 3, Sonic & Knuckles, Sonic 3 & Knuckles, other regions) and other Mega Drive games.
- **Saves:** automatic battery save, 8 save-state slots with thumbnails, quick save/load, auto state on exit.
- **Time:** rewind with a **timeline** (tap ◀◀ and the game pauses: go back, go forward or drag to any moment, in slow motion if you want, then tap *PARAR E JOGAR DAQUI* to keep playing from there), fast-forward (2x-6x), slow motion, game speed 0.5x-4x.
- **Video:** 7 filters (sharp, smooth, sharp-bilinear, scanlines, CRT, LCD, arcade), curvature, vignette, glow, RGB shift, VHS noise, ghosting, brightness/contrast/saturation, tints (B&W, sepia, Game Boy, inverted, night), **11 one-tap presets**, core NTSC filter, overscan, aspect modes, FPS counter, 60 Hz lock.
- **Audio:** volume, mono/stereo, FM chip choice (MAME/Nuked), separate music/effects volume, low-pass filter.
- **Controls:** round D-pad with a cross inside (fixed or floating), a single jump button, Start/**SUPER**/Menu/Rewind/Fast-forward, optional quick save/load buttons, move/resize every button (portrait and landscape separately), opacity, size, haptics, left-handed mode.
- **Gamepad & keyboard** with button remapping; the 2nd gamepad is player 2. Optional auto-hide of on-screen buttons when a gamepad is used.
- **Cheats** (Game Genie / Action Replay), screenshots, forced region, no sprite limit.

## 📲 How to install

**Path A (easiest): Fork**

1. Log in to GitHub and tap **Fork** on this repository.
2. In **your fork**, open the **Actions** tab and tap **"I understand my workflows, go ahead and enable them"**.
3. Pick **Compilar APK e publicar release** → **Run workflow** → run it.
4. Wait ~5-10 minutes for the green ✅.
5. Open **Releases**, then download **`Sonic3Port.apk`**.

**Path B: from a .zip** - create a new repository and upload **everything** (including the hidden `.github` folder and `app/sonic.keystore`; easiest on a computer), then follow steps 2-5 above.

**Install the APK:** open the file, allow **"Install unknown apps"** for your browser/file manager when Android asks, then tap Install. If Play Protect warns, choose **Install anyway**. To **update**, install the new APK **over** the old one (no uninstall needed; saves are kept. Uninstalling deletes them).

## 🎲 First game

1. Open the app → **ESCOLHER ROM** → select your ROM file.
2. Tap **▶ JOGAR**.
3. Open the in-game menu with the **II** button (or the phone's Back button, or the controller's Xbox/Home button).

## 🧩 Quick guides

- **Move/resize buttons:** menu → *Editar controles* → drag a button; tap it and use **+ / −**; tap *Concluído*.
- **Gamepad:** just connect and press a button. Default (Xbox style): X/A/B = jump, Start = Start, Xbox/Home = menu, L2 = open rewind, R2 = fast-forward. Remap in *Configurações → Controle físico*.
- **Screen look:** menu → *Predefinições de imagem* (presets), or *Configurações → Efeitos de tela* for detailed sliders.
- **SUPER button:** presses jump twice for you, which is how Sonic 3 transforms into Super Sonic (needs all 7 Chaos Emeralds and 50 rings).
- **Rewind timeline:** tap ◀◀ (or L2) → ◀ plays backward, ▶ forward, ⏮/⏭ step, drag the bar to jump, the speed pill cycles 0.25x-2x (starts at 0.5x), **■ PARAR E JOGAR DAQUI** resumes from that exact moment. On a gamepad: left/right move in time, any action button resumes.
- **Cheats:** menu → *Trapaças* → *Adicionar*. Game Genie `XXXX-XXXX` or Action Replay `XXXXXX:XXXX`.
- **Stuttering:** turn on *Mostrar FPS* (should be about 60), keep *Travar a tela em 60 Hz* on, and keep the game speed at 1x. On weak phones turn off Rewind and heavy effects.
- **No sound:** check the media volume, then menu → *Informações de som*; if the sample counter does not rise, open an issue with that text.

## 🔧 Build failed?

Open the failed run in **Actions**, open the red step, and scroll to **"What went wrong"**. "Could not resolve/GET" errors are usually temporary network issues: the workflow already retries 3 times, otherwise tap **Re-run all jobs**. For anything else, open an issue with those lines.

**Building locally:** the emulator core (`.so`) is **not** in the repo. Download `genesis_plus_gx_libretro_android.so.zip` for `arm64-v8a` and `armeabi-v7a` from `https://buildbot.libretro.com/nightly/android/latest/<ABI>/`, save each as `app/src/main/jniLibs/<ABI>/libgpgx_libretro.so`, then run `assembleRelease` (Gradle 8.5, JDK 17).

## ❓ FAQ

- **No online multiplayer;** two players is local with two gamepads.
- **The app does not merge Sonic & Knuckles + Sonic 3.** Use an already combined 4 MB ROM for the full game.
- **No save export/import yet.** Saves live inside the app.
- **Android only.**

## 🔑 Signing key notice

`app/sonic.keystore` is included with a public password on purpose, so every new build installs **over** the previous one. Fine for personal use. If you publish your own app, create your own key and change the password in `app/build.gradle.kts`.

## 📜 About ROMs

This project **does not include, distribute or help download ROMs or games**. Use only copies of games **you own**. *Sonic the Hedgehog*, *Sega*, *Mega Drive* and *Genesis* are trademarks of their owners; this project is not affiliated with Sega.

## 🙏 Credits

**Genesis Plus GX** by Eke-Eke and contributors, used through **libretro**. The core is downloaded at build time and has its **own license (non-commercial use)**. Please respect it when distributing. The app code (Kotlin and C++) belongs to the maintainer of this repository.
