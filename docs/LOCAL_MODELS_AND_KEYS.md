# YourDrive 0.3.0-alpha — lightweight local AI and API accounts

## Local models

The download catalog provides three alternatives. YourDrive stores one active model artifact. Installing another keeps the existing artifact until the new artifact passes SHA-256 verification; replacing it then frees its storage. Remove the old model first if there is not enough room to download the new one next to it. Inference is performed by the existing pinned LiteRT-LM engine, on Android ARM64 CPU.

| Profile | Download | Purpose | Distribution |
|---|---:|---|---|
| Tiny | 142,819,328 bytes | Basic, primarily English requests; limited reasoning | [SmolLM2-135M-Instruct](https://huggingface.co/litert-community/SmolLM2-135M-Instruct/blob/749fc23bc8d7ef89db031d075004289c88f41c2f/SmolLM2_135M_Instruct.litertlm) |
| Lite | 647,377,840 bytes | Basic questions and short drafts | [Qwen2-0.5B-Instruct](https://huggingface.co/litert-community/Qwen2-0.5B-Instruct/blob/0e209e163e1bc302c19d0fb67101e6ca2cdd1fcb/Qwen2_0.5B_Instruct.litertlm) |
| Full | ~2.58 GB | Higher capability and larger memory requirements | [Gemma 4 E2B](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/tree/95d108359598714b42933b5efff29987823e688b) |

The first two model repositories declare Apache-2.0. The pinned SHA-256 digests and file lengths are in LocalModel.kt. The models are separate downloads, not bundled in the APK. Size is not runtime RAM; device compatibility and inference speed remain to be verified. Smaller profiles have deliberately shorter input and context limits. Offline phone action routing is independent of the model. Gujarati/Hindi quality on tiny models is not guaranteed.

Official [Gemma 3 270M](https://huggingface.co/litert-community/gemma-3-270m-it/tree/main) and [Gemma 3 1B](https://huggingface.co/litert-community/Gemma3-1B-IT/tree/main) repositories gate their weights behind license acceptance. The app opens the official source and keeps checksum-verified manual import; it does not bypass that gate.

## API key setup

1. Models > Cloud accounts & keys. Select provider and Key 1, 2 or 3.
2. Paste the key and choose model. Gemini defaults to Auto (stable Flash-Lite/Flash), replacing the old hardcoded gemini-2.5-flash default. The models/ prefix is accepted. Select Save key & settings.
3. The key field clears only after encrypted write, synchronous persistence and read-back succeed. A separate status indicates Saved (encrypted), Not saved or Unreadable. Legacy primary keys for built-in providers remain accessible. Custom endpoint credentials are now bound to the exact endpoint and must be re-entered if migrated from the old generic custom key.
4. Gemini: Refresh models explicitly fetches the supported model list. Select a returned model or keep Auto. Model listing alone does not prove generation is enabled.
5. Select Test connection and confirm. A small fixed greeting is sent; no attachments, screen data or conversation are included. A successful actual text response verifies that the selected model and credential worked at test time. Provider account quotas or charges may apply.
6. Select Use cloud AI. Local stays available, and each cloud task still requires user consent. Key slots are independently stored; selecting a different slot never sends data or rotates keys automatically.

Built-in provider choices: Gemini, OpenAI, Anthropic Claude, OpenRouter, Groq, DeepSeek, Mistral, Cerebras and custom HTTPS OpenAI-compatible endpoint. Availability varies by provider, account, region and model. Save & test verifies the chosen settings; HTTP 400/401/402/403/404/429 and server/network failures have specific safe diagnostics. Provider error bodies are not displayed because they may echo credentials.

Official references: [Gemini model list](https://aistudio.google.com/api-reference/models/list-models), [generation](https://aistudio.google.com/api-reference/generate-content), [API troubleshooting](https://aistudio.google.com/docs/troubleshooting).

## Validation scope

Regression tests use fake test credentials and an intercepted HTTP transport, including provider key-slot isolation, discovery, URI construction, Google auth header, model output filtering, no network request when key missing, and redacted provider errors. Android Keystore read-back and actual Gemini inference must still be tested on the physical device; no user's private key is available to CI. No Play Protect approval is implied.
