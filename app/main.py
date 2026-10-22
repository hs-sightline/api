"""Public Sightline API.

The mobile and web clients talk only to this service. During the first split
phase, analysis routes are forwarded to the private AI service over HTTP. This
keeps repository and process boundaries real while the record/auth APIs are
migrated into this service incrementally.
"""

import os
from contextlib import asynccontextmanager
from pathlib import Path

import httpx
from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import FileResponse, Response
from fastapi.staticfiles import StaticFiles


ROOT = Path(__file__).resolve().parents[1]
DIST = ROOT / "dist"
AI_SERVICE_URL = os.getenv("AI_SERVICE_URL", "http://127.0.0.1:8770").rstrip("/")
FORWARDED_METHODS = ["GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "HEAD"]
REQUEST_HEADERS_TO_DROP = {"connection", "content-length", "host", "origin", "transfer-encoding"}
RESPONSE_HEADERS_TO_DROP = {
    "connection", "content-encoding", "content-length", "keep-alive",
    "proxy-authenticate", "proxy-authorization", "te", "trailer",
    "transfer-encoding", "upgrade",
}


def create_app(ai_transport=None):
    @asynccontextmanager
    async def lifespan(app: FastAPI):
        timeout = httpx.Timeout(connect=5, read=180, write=180, pool=5)
        app.state.ai = httpx.AsyncClient(
            base_url=AI_SERVICE_URL,
            timeout=timeout,
            follow_redirects=False,
            transport=ai_transport,
        )
        yield
        await app.state.ai.aclose()

    app = FastAPI(title="Sightline API", version="0.1.0", lifespan=lifespan)

    @app.middleware("http")
    async def security_headers(request: Request, call_next):
        response = await call_next(request)
        response.headers["X-Content-Type-Options"] = "nosniff"
        response.headers["Referrer-Policy"] = "same-origin"
        response.headers["X-Sightline-Service"] = "api"
        return response

    @app.get("/health")
    async def health():
        try:
            response = await app.state.ai.get("/api/health")
            ai_ok = response.status_code == 200
        except httpx.HTTPError:
            ai_ok = False
        return {"ok": ai_ok, "service": "api", "ai_service": AI_SERVICE_URL, "ai_reachable": ai_ok}

    @app.api_route("/api/{path:path}", methods=FORWARDED_METHODS)
    async def proxy_ai(path: str, request: Request):
        headers = {
            name: value for name, value in request.headers.items()
            if name.lower() not in REQUEST_HEADERS_TO_DROP
        }
        try:
            upstream = await app.state.ai.request(
                request.method,
                f"/api/{path}",
                params=list(request.query_params.multi_items()),
                headers=headers,
                content=await request.body(),
            )
        except httpx.HTTPError as exc:
            raise HTTPException(503, "AI 분석 서버에 연결할 수 없습니다.") from exc
        response_headers = {
            name: value for name, value in upstream.headers.items()
            if name.lower() not in RESPONSE_HEADERS_TO_DROP
        }
        return Response(
            upstream.content,
            status_code=upstream.status_code,
            headers=response_headers,
            media_type=upstream.headers.get("content-type"),
        )

    @app.get("/")
    async def home():
        return FileResponse(DIST / "index.html")

    app.mount("/static", StaticFiles(directory=DIST), name="static")
    return app


app = create_app()
