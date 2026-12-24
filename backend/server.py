"""Private single-worker Flask API. Run only behind an HTTPS reverse proxy."""
import hmac
import os
import shutil
import tempfile
import threading
import time
import uuid
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from flask import Flask, request, jsonify, send_file
from pipeline import Models, dub, probe, UserError

MAX_BYTES = 50 * 1024 * 1024
TTL = 3600
def create_app(token=None, model_factory=Models):
    token = token or os.environ.get("KMZ_ACCESS_TOKEN", "")
    if len(token) < 32:
        raise RuntimeError("Configure a private KMZ_ACCESS_TOKEN of at least 32 characters.")
    app = Flask(__name__)
    app.config["MAX_CONTENT_LENGTH"] = MAX_BYTES
    root = Path(tempfile.mkdtemp(prefix="kmz-"))
    lock = threading.Lock()
    jobs = {}
    executor = ThreadPoolExecutor(max_workers=1)
    models = None

    def clean():
        now = time.monotonic()
        for jid, job in list(jobs.items()):
            if job["state"] in ("complete","failed") and now-job["updated"] > TTL:
                shutil.rmtree(root / jid,ignore_errors=True)
                del jobs[jid]

    def janitor():
        while True:
            time.sleep(60)
            with lock:
                clean()
    threading.Thread(target=janitor,daemon=True).start()

    @app.before_request
    def authenticate():
        if request.endpoint == "health":
            return None
        got = request.headers.get("Authorization", "")
        if not hmac.compare_digest(got.encode(), ("Bearer "+token).encode()):
            return jsonify(error="Access denied. Check your private server access code."),401

    @app.errorhandler(413)
    def oversized(_):
        return jsonify(error="Video exceeds the 50 MB limit."),413

    @app.get("/v1/health")
    def health():
        return jsonify(service="KMZ AI", language="ha", max_bytes=MAX_BYTES, max_seconds=120)

    def update(jid,state,progress,error=None):
        with lock:
            jobs[jid].update(state=state,progress=progress,updated=time.monotonic(),error=error)

    def worker(jid):
        nonlocal models
        folder = root / jid
        source = folder / "source.mp4"
        try:
            probe(source)
            update(jid,"loading_models",5)
            if models is None:
                models = model_factory()
            dub(source,folder,models,lambda stage,pct:update(jid,stage,pct))
            update(jid,"complete",100)
        except UserError as e:
            update(jid,"failed",0,str(e))
        except Exception:
            app.logger.exception("Dubbing failed")
            update(jid,"failed",0,"Dubbing failed. Check the video or contact your server administrator.")
        finally:
            for item in folder.iterdir():
                if item.name != "dubbed.mp4" or jobs[jid]["state"] != "complete":
                    item.unlink(missing_ok=True)

    @app.post("/v1/jobs")
    def start():
        if request.headers.get("X-KMZ-Rights") != "confirmed":
            return jsonify(error="Confirm you have permission to dub this video."),400
        if request.mimetype != "video/mp4":
            return jsonify(error="Only MP4 uploads are supported."),415
        if request.content_length is None or not 0 < request.content_length <= MAX_BYTES:
            return jsonify(error="Choose an MP4 between 1 byte and 50 MB."),400
        with lock:
            clean()
            if any(j["state"] not in ("complete","failed") for j in jobs.values()):
                return jsonify(error="The server is busy. Please try again later."),429
            if len(jobs) >= 8:
                return jsonify(error="Temporary storage is full. Try again later."),429
            jid = uuid.uuid4().hex
            folder = root / jid
            folder.mkdir()
            jobs[jid] = dict(state="uploading",progress=0,updated=time.monotonic(),error=None)
        try:
            with (folder/"source.mp4").open("wb") as out:
                shutil.copyfileobj(request.stream,out,1024*1024)
            if (folder/"source.mp4").stat().st_size != request.content_length:
                raise ValueError("Incomplete upload")
        except Exception:
            with lock:
                jobs.pop(jid,None)
            shutil.rmtree(folder,ignore_errors=True)
            return jsonify(error="Upload interrupted. Please try again."),400
        update(jid,"queued",0)
        executor.submit(worker,jid)
        return jsonify(id=jid),202

    @app.get("/v1/jobs/<jid>")
    def status(jid):
        with lock:
            clean()
            job = jobs.get(jid)
            if not job:
                return jsonify(error="Job not found or expired."),404
            return jsonify({k:v for k,v in job.items() if k!="updated"})

    @app.get("/v1/jobs/<jid>/video")
    def result(jid):
        with lock:
            clean()
            if jid not in jobs or jobs[jid]["state"] != "complete":
                return jsonify(error="Video is not ready or has expired."),404
            return send_file(root/jid/"dubbed.mp4",mimetype="video/mp4",as_attachment=True,download_name="KMZ-Hausa.mp4")
    return app
