# Lowtide UI (Fabric, Minecraft 26.3)

UNTESTED: this source has not been compiled against Minecraft or run in game.

## Build
Option A, on your PC: install JDK 25 and Gradle 9.7.1, then run `gradle build` in this folder.
Option B, no installs: upload the folder contents (including `.github`) to a new GitHub repo,
open the Actions tab, wait for "build", and download the `lowtide-ui` artifact.

The jar is in `build/libs/`. Put it in `.minecraft/mods` with Fabric Loader and Fabric API.

## Backgrounds
Drag a file onto the title screen, or put files in `.minecraft/config/lowtide/`.
- Pictures: png, jpg, bmp
- GIF: first 300 frames
- Video: mp4, webm, mov, mkv. Needs ffmpeg: either on your PATH, or copy
  ffmpeg.exe into `config/lowtide/`. Video plays at 720p 30fps with no sound.
