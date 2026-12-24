FROM python:3.11-slim
RUN apt-get update && apt-get install -y --no-install-recommends ffmpeg && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir torch --index-url https://download.pytorch.org/whl/cpu && pip install --no-cache-dir -r requirements.txt
RUN useradd -m -u 10001 kmz
COPY pipeline.py server.py ./
USER kmz
ENV PYTHONUNBUFFERED=1
EXPOSE 8000
CMD ["gunicorn","--workers","1","--threads","4","--timeout","180","--bind","0.0.0.0:8000","server:create_app()"]
