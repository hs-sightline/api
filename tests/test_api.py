import json
import unittest

import httpx
from fastapi.testclient import TestClient

from app.main import create_app


def ai_handler(request: httpx.Request):
    if request.url.path == "/api/health":
        return httpx.Response(200, json={"ok": True, "app": "sightline", "service": "ai"})
    if request.url.path == "/api/echo":
        return httpx.Response(201, content=request.content, headers={"content-type": "application/json"})
    return httpx.Response(404, json={"detail": "not found"})


class ApiGatewayTests(unittest.TestCase):
    def setUp(self):
        app = create_app(httpx.MockTransport(ai_handler))
        self.context = TestClient(app)
        self.client = self.context.__enter__()

    def tearDown(self):
        self.context.__exit__(None, None, None)

    def test_health_reports_ai_connection(self):
        result = self.client.get("/health")
        self.assertEqual(result.status_code, 200)
        self.assertTrue(result.json()["ai_reachable"])

    def test_api_request_is_forwarded(self):
        result = self.client.post("/api/echo", json={"message": "hello"})
        self.assertEqual(result.status_code, 201)
        self.assertEqual(json.loads(result.content), {"message": "hello"})

    def test_web_prototype_is_served(self):
        result = self.client.get("/")
        self.assertEqual(result.status_code, 200)
        self.assertIn("Sightline", result.text)


if __name__ == "__main__":
    unittest.main()
