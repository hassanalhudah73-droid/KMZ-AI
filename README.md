# KMZ AI – Every Movie. Every Language.

Version 0.2 is a **private, noncommercial English-to-Hausa dubbing research prototype**.
The native Android client selects MP4 files, uploads over HTTPS, shows job progress,
downloads the result and saves it using the Android document picker. No Chrome or
Termux is needed for users. It requires a separately hosted backend; GitHub Actions
builds the APK and tests the media pipeline, but does not host the service.

## What is implemented
- 50 MB / 120 second MP4 input limit; permission confirmation.
- Server-side FFmpeg extraction; faster-whisper base CPU English ASR with timestamps.
- NLLB-200 distilled 600M translation (eng_Latn → hau_Latn).
- MMS Hausa speech, timing fit, silent gaps, MP4 muxing with new speech track.
- One private job at a time; temporary media expires after one hour; no account system.
- All API requests require a private access code. No provider API secret in Android.
- No voice cloning, background soundtrack retention, lip sync, full films, other
  languages or commercial production readiness. Quality requires human evaluation.

## Private backend setup (administrator only)
Docker + sufficient CPU RAM/disk and an HTTPS reverse proxy are required.
The first model download is large and inference is CPU-intensive. No paid provider
is configured. Public model weights are downloaded to the server; if authentication
ever becomes necessary, use the host's secret manager for HF_TOKEN, never GitHub
source or the APK. Revoke any previously disclosed Hugging Face tokens.

Build from the backend folder: docker build -t kmz-backend .
Generate a strong random KMZ_ACCESS_TOKEN and inject it as a runtime secret.
Start the container with one Gunicorn worker (the provided Dockerfile default).
Bind the container to a private network and use an HTTPS reverse proxy with
50 MB request limit, upload timeout/rate limits, and access logging without
Authorization headers. Do not expose the raw HTTP service to the internet.
Supply the HTTPS origin and private access code directly to the authorized
Android tester, not in GitHub or chat. The code grants access to all jobs on
this instance, so never share it with untrusted users. Public launch requires
per-user authentication, storage isolation, robust rate limiting and quotas.
Temporary job files are held in process-local storage and lost on restart;
mount a secured model cache to avoid repeat downloads. Use data storage
appropriate for private media, and test deletion/restart cleanup before deployment.

Only upload video you own or have authorization to dub. Source bytes are sent to
your server. The output replaces the full soundtrack with synthetic speech.
No AI provider API is called during processing, beyond initial model downloads.

## Model attribution and licensing
- faster-whisper: https://github.com/SYSTRAN/faster-whisper
- Meta NLLB: https://huggingface.co/facebook/nllb-200-distilled-600M
- Meta MMS Hausa: https://huggingface.co/facebook/mms-tts-hau
NLLB and MMS model weights are CC-BY-NC 4.0, for noncommercial evaluation only.
Do not use this stack for a commercial release without obtaining appropriate
rights or replacing the models with commercially licensed alternatives.
The CI test uses silent fixtures and fake model outputs to check timing/muxing.
It does not certify speech recognition, translation or synthesis quality.
