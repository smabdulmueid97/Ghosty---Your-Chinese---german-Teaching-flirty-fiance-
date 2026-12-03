# Ghosty 鬼鬼 – offline Chinese tutor (Android)

Build: install Android SDK + NDK 27.2.12479018, then
    git clone --depth 1 https://github.com/ggml-org/llama.cpp ghosty/llama.cpp
    git clone --depth 1 --recurse-submodules https://github.com/leejet/stable-diffusion.cpp ghosty/sdcpp
    cd ghosty && ./gradlew assembleRelease
APK: app/build/outputs/apk/release/app-release.apk
Every push to main also builds the APK in GitHub Actions.

Persona and modes: app/src/main/java/com/ghosty/app/Persona.kt
Light models:    MODELS.md
Native engine:   app/src/main/cpp/ghosty.cpp (llama.cpp)

## v2.1: fast and uncensored

- Image and video prompts have no filter for adults. The only block is
  anything under 18, and that block stays. Ghosty is 18+ only.
- Faster defaults: images 384px and 12 steps, videos 256px, 13 frames and
  20 steps. Use a turbo model from MODELS.md for the biggest speed win.
