FROM python:3.11-slim
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1
WORKDIR /app/backend
COPY backend/requirements.txt ./
RUN pip install --no-cache-dir -r requirements.txt
COPY backend/adapter.py backend/prompts.py backend/server.py backend/vision.py backend/xfyun.py ./
COPY englishwei/src/main/res/raw/vision_*.txt /app/englishwei/src/main/res/raw/
RUN python -c "from prompts import build_prompt; assert all(build_prompt(x) for x in ['BASIC','INTERMEDIATE','ADVANCED'])"
USER 65534:65534
ENTRYPOINT ["python","-m","uvicorn","adapter:app","--host","0.0.0.0","--port","8788","--workers","1","--no-access-log"]
