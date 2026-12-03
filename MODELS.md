# Ghosty models: small and fast

Ghosty runs fully on the phone. Speed comes from the model you pick: a
smaller model, fewer steps and a smaller picture. These are the light picks,
all verified on Hugging Face. Download the file, then pick it in Settings
under the matching slot.

## Chat (.gguf, Chat slot)

Pick the Q4_K_M file. Smaller is faster on a phone.

- Qwen2.5-1.5B-Instruct, about 1 GB, the fastest pick:
  https://huggingface.co/bartowski/Qwen2.5-1.5B-Instruct-GGUF
- Qwen2.5-3B-Instruct, about 2 GB, better answers, still fast:
  https://huggingface.co/bartowski/Qwen2.5-3B-Instruct-GGUF
- Llama-3.2-3B-Instruct, about 2 GB:
  https://huggingface.co/bartowski/Llama-3.2-3B-Instruct-GGUF

## Image (.safetensors checkpoint, Image slot)

Use a turbo model so a picture needs only a few steps. Set the sampler to
`lcm` for the LCM model, or `euler_a` for SD-Turbo, and steps to 4-8.

- SD-Turbo, 1-4 steps:
  https://huggingface.co/stabilityai/sd-turbo
- LCM-Dreamshaper v7, 4-8 steps:
  https://huggingface.co/SimianLuo/LCM_Dreamshaper_v7

## Video (.safetensors, Video slot)

- Wan 2.1 text-to-video 1.3B, the light video model:
  https://huggingface.co/Wan-AI/Wan2.1-T2V-1.3B

## Uncensored

Ghosty adds no filter to adult image or video prompts. The only block in
the app is anything under 18, and that block stays: Ghosty is 18+ only.

For chat, the XXX mode prompt already steers the model. But a small aligned
chat model may still refuse explicit chat. Fully uncensored (abliterated)
chat models in GGUF are mostly 7B and bigger, which is slow on a phone, so
the fast pick above is a trade: speed first, XXX mode steering second.
