from tests.conftest import melody, write_wav


def test_health(client, storage):
    body = client.get("/health").json()
    assert body["status"] == "UP"
    assert body["demucs_model"]
    assert body["storage_root"] == str(storage.resolve())


def test_analyze_endpoint(client, storage):
    write_wav(storage / "uploads" / "a.wav", melody([262, 330, 392] * 4))
    response = client.post("/api/v1/analyze", json={"path": "uploads/a.wav"})
    assert response.status_code == 200
    assert response.json()["duration_seconds"] > 8


def test_analyze_traversal_is_rejected(client, storage):
    response = client.post("/api/v1/analyze", json={"path": "../../etc/passwd"})
    assert response.status_code == 422


def test_request_validation(client, storage):
    response = client.post("/api/v1/evaluate", json={"recording_path": "a.wav"})
    assert response.status_code == 422
