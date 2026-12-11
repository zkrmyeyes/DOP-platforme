FROM python:3.12-slim
RUN useradd --system --uid 10001 app
WORKDIR /srv
COPY requirements.txt .
# S34 : verrou complet avec empreintes SHA-256 (requirements.in -> requirements.txt, pip-compile), roues binaires seulement
RUN pip install --no-cache-dir --require-hashes --only-binary=:all: -r requirements.txt
COPY app app
USER 10001
EXPOSE 8090
CMD ["uvicorn","app.main:app","--host","0.0.0.0","--port","8090"]
