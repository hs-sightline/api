import os

import uvicorn


if __name__ == "__main__":
    os.environ.setdefault("AI_SERVICE_URL", "http://127.0.0.1:8770")
    uvicorn.run("app.main:app", host="127.0.0.1", port=8765)
