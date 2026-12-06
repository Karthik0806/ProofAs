"""Run against a started Compose stack. Creates one demo outreach record."""
import concurrent.futures
import os
import http.cookiejar
import json
import time
import urllib.request
import urllib.error
import uuid
from pathlib import Path

BASE = os.getenv("PROOFAS_URL", "http://localhost:8080")
cookies = http.cookiejar.CookieJar()
browser = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cookies))


def api(path, method="GET", body=None, content_type="application/json", client=browser):
    if isinstance(body, dict):
        body = json.dumps(body).encode()
    request = urllib.request.Request(
        BASE + "/api" + path, method=method, data=body,
        headers={"X-ProofAs-Request": "1", "Content-Type": content_type},
    )
    with client.open(request, timeout=10) as response:
        return json.load(response) if response.status != 204 else None


def import_pdf():
    pdf = Path(__file__).resolve().parents[1] / "src/main/resources/static/sample-resume.pdf"
    boundary = uuid.uuid4().hex
    header = (
        f"--{boundary}\r\n"
        'Content-Disposition: form-data; name="file"; filename="sample-resume.pdf"\r\n'
        "Content-Type: application/pdf\r\n\r\n"
    )
    return api("/resume", "POST", header.encode() + pdf.read_bytes() + f"\r\n--{boundary}--\r\n".encode(),
               f"multipart/form-data; boundary={boundary}")


def captured(path):
    for _ in range(10):
        try:
            return api(path + "/preview")
        except urllib.error.HTTPError as error:
            if error.code != 404:
                raise
            time.sleep(0.3)
    raise AssertionError("Mailpit did not capture the test email")


def expect_http(code, request):
    try:
        request()
    except urllib.error.HTTPError as error:
        assert error.code == code, error
    else:
        raise AssertionError(f"Expected HTTP {code}")


def main():
    expect_http(401, lambda: api("/profile"))
    credentials = {"email": f"demo-{uuid.uuid4().hex}@example.test", "password": "local-smoke-demo"}
    assert api("/auth/signup", "POST", credentials)["email"] == credentials["email"]
    assert api("/profile")["name"] == ""
    profile = import_pdf()
    assert profile["name"] == "Riya Rao" and profile["education"] == "IIT Bombay", profile
    assert api("/profile", "PUT", profile) == profile
    assert api("/profile") == profile

    matches = api("/matches")
    assert len(matches) == 12
    assert len({item["founder"]["startupName"] for item in matches}) == 6
    founder_id = matches[0]["founder"]["id"]
    assert matches[0]["evidence"], matches[0]
    draft = api(f"/founders/{founder_id}/draft")
    draft["subject"] = "ProofAs sample " + uuid.uuid4().hex[:10]
    path = f"/outreach/{founder_id}"
    assert api(path, "PUT", draft)["deliveryStatus"] == "DRAFT"

    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as executor:
        futures = [executor.submit(api, path + "/send-test", "POST", draft) for _ in range(2)]
        deliveries = [future.result() for future in futures]
    assert {entry["deliveryStatus"] for entry in deliveries} <= {"TEST_SENT", "SENDING"}, deliveries
    assert len({entry["attemptId"] for entry in deliveries}) == 1
    message = captured(path)
    assert message["subject"] == draft["subject"] and message["recipient"] == "preview@example.test"
    assert message["body"].strip() == draft["body"].strip()
    other = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
    api("/auth/signup", "POST", {**credentials, "email": f"other-{uuid.uuid4().hex}@example.test"}, client=other)
    expect_http(404, lambda: api(path + "/preview", client=other))
    assert api("/profile", client=other)["name"] == ""
    item = api(path + "/outcome", "PUT", {"outcome": "CALL_BOOKED", "note": "Simulated outcome"})
    assert item["outcome"] == "CALL_BOOKED" and item["deliveryStatus"] == "TEST_SENT"
    assert api("/outreach")[0]["note"] == "Simulated outcome"
    api("/auth/logout", "POST")
    expect_http(401, lambda: api("/profile"))
    api("/auth/login", "POST", credentials)
    assert api("/profile")["name"] == "Riya Rao"
    print(f"Verified account isolation, résumé, {founder_id}, Mailpit preview, and tracked outcome.")


if __name__ == "__main__":
    main()
