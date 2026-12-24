"""Noncommercial research prototype. Models load only on the dubbing worker."""
import json
import math
import subprocess
import wave
from pathlib import Path

MAX_SECONDS = 120
RATE = 16000

class UserError(ValueError):
    pass

def ff(*args):
    subprocess.run(["ffmpeg", "-nostdin", "-hide_banner", "-loglevel", "error", "-y", *map(str,args)],
                   check=True, timeout=180, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)

def probe(path):
    data = json.loads(subprocess.check_output(["ffprobe", "-v", "error", "-f", "mov", "-enable_drefs", "0", "-protocol_whitelist", "file,pipe", "-show_streams", "-show_format", "-of", "json", str(path)], timeout=30))
    duration = float(data["format"]["duration"])
    if not math.isfinite(duration) or not 0 < duration <= MAX_SECONDS:
        raise UserError("Choose a video no longer than 2 minutes.")
    streams = data["streams"]
    if not any(s["codec_type"] == "video" for s in streams) or not any(s["codec_type"] == "audio" for s in streams):
        raise UserError("The video must contain picture and sound.")
    return duration

class Models:
    def __init__(self):
        import torch
        from faster_whisper import WhisperModel
        from transformers import AutoTokenizer, AutoModelForSeq2SeqLM, VitsModel
        self.torch = torch
        torch.set_num_threads(2)
        self.asr = WhisperModel("base", device="cpu", compute_type="int8", cpu_threads=2)
        self.mt_tokenizer = AutoTokenizer.from_pretrained("facebook/nllb-200-distilled-600M", src_lang="eng_Latn")
        self.mt = AutoModelForSeq2SeqLM.from_pretrained("facebook/nllb-200-distilled-600M", use_safetensors=True).eval()
        self.tts_tokenizer = AutoTokenizer.from_pretrained("facebook/mms-tts-hau")
        self.tts = VitsModel.from_pretrained("facebook/mms-tts-hau", use_safetensors=True).eval()

    def transcribe(self, path):
        segments, _ = self.asr.transcribe(str(path), language="en", vad_filter=True, beam_size=3)
        return [(s.start,s.end,s.text.strip()) for s in segments if s.text.strip()]

    def translate(self, text):
        inputs = self.mt_tokenizer(text, return_tensors="pt", truncation=True, max_length=512)
        with self.torch.inference_mode():
            output = self.mt.generate(**inputs, forced_bos_token_id=self.mt_tokenizer.convert_tokens_to_ids("hau_Latn"), max_new_tokens=512)
        return self.mt_tokenizer.batch_decode(output, skip_special_tokens=True)[0].strip()

    def speak(self, text, destination):
        inputs = self.tts_tokenizer(text, return_tensors="pt")
        with self.torch.inference_mode():
            samples = self.tts(**inputs).waveform.squeeze().clamp(-1,1).mul(32767).to(self.torch.int16).cpu().numpy()
        with wave.open(str(destination), "wb") as out:
            out.setnchannels(1); out.setsampwidth(2); out.setframerate(self.tts.config.sampling_rate)
            out.writeframes(samples.tobytes())

def fit_segment(source, destination, seconds):
    with wave.open(str(source), "rb") as audio:
        length = audio.getnframes() / audio.getframerate()
    if length <= 0:
        raise UserError("Speech synthesis produced no audio.")
    # Speed up only when the synthesized line exceeds its available slot.
    ratio = max(1, length / seconds)
    factors = []
    while ratio > 2:
        factors.append("atempo=2")
        ratio /= 2
    if ratio > 1.001:
        factors.append(f"atempo={ratio:.6f}")
    factors.extend(["apad", f"atrim=duration={seconds:.6f}"])
    ff("-i",source,"-af",",".join(factors),"-ar",RATE,"-ac",1,"-c:a","pcm_s16le",destination)

def dub(video, folder, models, progress):
    duration = probe(video)
    audio = folder / "source.wav"
    progress("extracting", 10)
    ff("-f","mov","-enable_drefs","0","-protocol_whitelist","file,pipe","-i",video,"-map","0:a:0","-vn","-ar",RATE,"-ac",1,"-c:a","pcm_s16le",audio)
    progress("transcribing", 20)
    segments = sorted(models.transcribe(audio), key=lambda item:item[0])
    if not segments:
        raise UserError("No English speech was detected.")
    track = bytearray(round(duration*RATE)*2)
    progress("translating", 35)
    translated = [(start,end,models.translate(text)) for start,end,text in segments]
    progress("synthesizing", 55)
    used = 0
    cursor = 0
    for i,(start,end,text) in enumerate(translated):
        start = max(0,start,cursor/RATE)
        end = min(duration,end)
        if end-start < 0.10 or not text:
            continue
        raw, fitted = folder / "speech.wav", folder / "fitted.wav"
        models.speak(text, raw)
        fit_segment(raw,fitted,end-start)
        begin = min(len(track)//2,round(start*RATE))
        limit = min(len(track)//2, round(end*RATE))
        with wave.open(str(fitted),"rb") as f:
            frames = f.readframes(limit-begin)
        track[begin*2:begin*2+len(frames)] = frames
        cursor = begin + len(frames)//2
        used += 1
        progress("synthesizing",55+int(30*(i+1)/len(translated)))
    if not used:
        raise UserError("No usable speech segments were generated.")
    dubbed = folder / "dubbed.wav"
    with wave.open(str(dubbed),"wb") as out:
        out.setnchannels(1); out.setsampwidth(2); out.setframerate(RATE); out.writeframes(track)
    progress("combining", 90)
    output = folder / "dubbed.mp4"
    # Replace original audio entirely; no source soundtrack or voice cloning.
    ff("-f","mov","-enable_drefs","0","-protocol_whitelist","file,pipe","-i",video,"-i",dubbed,"-map","0:v:0","-map","1:a:0","-vf","scale=1280:720:force_original_aspect_ratio=decrease:force_divisible_by=2","-c:v","libx264","-preset","veryfast","-crf",23,"-pix_fmt","yuv420p","-c:a","aac","-b:a","96k","-t",f"{duration:.6f}","-movflags","+faststart",output)
    return output
