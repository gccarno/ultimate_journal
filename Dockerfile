# Ultimate Journal: the FastAPI backend serving the built frontend.
# The app has no login of its own: never expose this container publicly.
#   docker build -t ultimate-journal .
#   docker run -p 127.0.0.1:8080:8080 -v journal-data:/data --env-file backend/.env ultimate-journal

FROM node:22-slim AS web
WORKDIR /app/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

FROM python:3.12-slim
COPY --from=ghcr.io/astral-sh/uv:0.9 /uv /bin/uv
WORKDIR /app/backend
COPY backend/pyproject.toml backend/uv.lock ./
RUN uv sync --frozen --no-dev --no-install-project
COPY backend/ ./
RUN uv sync --frozen --no-dev
COPY content/ /app/content/
COPY --from=web /app/frontend/dist /app/frontend/dist

ENV JOURNAL_HOST=0.0.0.0 \
    JOURNAL_PORT=8080 \
    JOURNAL_DB=/data/journal.db \
    JOURNAL_ALLOWED_HOSTS=localhost,127.0.0.1
VOLUME /data
EXPOSE 8080
CMD ["uv", "run", "--no-dev", "journal"]
