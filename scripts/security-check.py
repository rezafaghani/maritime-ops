"""Exercise the local Keycloak PKCE flow and organization authorization."""
import base64
import hashlib
import json
import secrets
import sys
import time
from uuid import uuid4
from datetime import datetime, timedelta, timezone
from html.parser import HTMLParser
from http.cookiejar import CookieJar, DefaultCookiePolicy
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.parse import parse_qs, urlencode, urljoin, urlsplit
from urllib.request import HTTPCookieProcessor, HTTPRedirectHandler, Request, build_opener

ORIGIN = "http://127.0.0.1:8180"
REALM = ORIGIN + "/realms/maritime-ops"
OIDC = REALM + "/protocol/openid-connect"
CALLBACK = "http://127.0.0.1:8765/callback"
API = "http://127.0.0.1:8082/api/v1/organizations"
PROFILE = "http://127.0.0.1:8083/api/v1/users/me"


class LoginForm(HTMLParser):
    action = None

    def handle_starttag(self, tag, attrs):
        attributes = dict(attrs)
        if tag == "form" and attributes.get("id") == "kc-form-login":
            self.action = attributes.get("action")


class CaptureRedirect(HTTPRedirectHandler):
    callback = None

    def redirect_request(self, request, response, code, message, headers, target):
        if target.startswith(CALLBACK + "?"):
            self.callback = target
            return None
        if not target.startswith(REALM + "/"):
            raise RuntimeError("Unexpected identity redirect destination.")
        return super().redirect_request(request, response, code, message, headers, target)


def options():
    settings = {}
    for line in Path(".env").read_text().splitlines():
        key, separator, value = line.partition("=")
        if separator and key in {"MARITIME_DEV_ADMIN_PASSWORD", "MARITIME_DEV_MEMBER_PASSWORD",
                                 "MARITIME_SHIPPING_CLIENT_SECRET", "MARITIME_SERVICE_CLIENT_SECRET"}:
            settings[key] = value
    return settings


def login(username, password):
    verifier = secrets.token_urlsafe(48)
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).decode().rstrip("=")
    state = secrets.token_urlsafe(24)
    redirect = CaptureRedirect()
    # Keycloak marks authentication cookies Secure. The browser test is confined to loopback.
    cookies = CookieJar(DefaultCookiePolicy(secure_protocols=("http", "https")))
    browser = build_opener(HTTPCookieProcessor(cookies), redirect)
    query = urlencode({
        "client_id": "maritime-desktop", "redirect_uri": CALLBACK, "response_type": "code",
        "scope": "openid", "state": state, "code_challenge": challenge, "code_challenge_method": "S256",
    })
    parser = LoginForm()
    with browser.open(OIDC + "/auth?" + query, timeout=10) as response:
        parser.feed(response.read().decode())
    action = urljoin(REALM + "/", parser.action or "")
    if not action.startswith(REALM + "/login-actions/"):
        raise RuntimeError("Keycloak login form missing or unexpected.")
    try:
        with browser.open(action, urlencode({"username": username, "password": password}).encode(), timeout=10):
            pass
    except HTTPError:
        if redirect.callback is None:
            raise RuntimeError("Keycloak login failed.") from None
    if redirect.callback is None:
        raise RuntimeError("Keycloak did not return an authorization code.")
    result = parse_qs(urlsplit(redirect.callback).query)
    if result.get("state") != [state] or not result.get("code"):
        raise RuntimeError("Invalid authorization callback.")
    exchange = urlencode({
        "grant_type": "authorization_code", "client_id": "maritime-desktop",
        "code": result["code"][0], "redirect_uri": CALLBACK, "code_verifier": verifier,
    }).encode()
    with browser.open(OIDC + "/token", exchange, timeout=10) as response:
        return json.load(response)["access_token"]


def api(method, path, status, token=None, payload=None, *, base=API, trace_id=None, actor=None):
    expected = status if isinstance(status, tuple) else (status,)
    header = {"Content-Type": "application/json"}
    if token:
        header["Authorization"] = "Bearer " + token
    if actor:
        header["X-Maritime-Actor-Token"] = actor
    if trace_id:
        header["traceparent"] = f"00-{trace_id}-{secrets.token_hex(8)}-01"
    data = json.dumps(payload).encode() if payload is not None else None
    try:
        with build_opener().open(Request(base + path, data=data, method=method, headers=header), timeout=10) as response:
            if response.status not in expected:
                raise RuntimeError(f"Expected {status} from {method} {path}, got {response.status}.")
            return json.load(response) if response.status != 204 else None
    except HTTPError as error:
        if error.code not in expected:
            raise RuntimeError(f"Expected {status} from {method} {path}, got {error.code}.") from None


def subject_of(token):
    claims = token.split(".")[1]
    return json.loads(base64.urlsafe_b64decode(claims + "=" * (-len(claims) % 4)))["sub"]


def client_token(client, secret, expected=200):
    body = urlencode({"grant_type": "client_credentials", "client_id": client, "client_secret": secret}).encode()
    try:
        with build_opener().open(OIDC + "/token", body, timeout=10) as response:
            if response.status != expected:
                raise RuntimeError(f"Unexpected token response for {client}.")
            return json.load(response)["access_token"]
    except HTTPError as error:
        if error.code != expected:
            raise RuntimeError(f"Unexpected token response for {client}: {error.code}.") from None


def check_collaboration(admin, member, organization, root, now, shipping_client=False):
    target = api("POST", "", 201, admin,
                 {"name": "Synthetic Grant Recipient " + secrets.token_hex(4), "type": "SHIPPING_LINE"})
    invitation = api("POST", root + "/members", 201, admin, {
        "subject": subject_of(admin), "role": "ORGANIZATION_ADMIN",
        "validFrom": (now - timedelta(minutes=1)).isoformat(),
        "validUntil": (now + timedelta(minutes=10)).isoformat(),
    })
    path = root + "/members/" + invitation["id"]
    api("POST", path + "/accept", 200, admin)
    grants = root + "/collaboration-grants"
    request = {
        "recipient": target["id"], "permission": "VIEW_SHIPPING_LINE", "resourceType": "SHIPPING_LINE",
        "validFrom": (now - timedelta(minutes=1)).isoformat(),
        "validUntil": (now + timedelta(minutes=5)).isoformat(),
    }
    api("POST", grants, 404, member, request)
    grant = api("POST", grants, 201, admin, request)
    if grant["grantor"] != organization["id"] or grant["status"] != "ACTIVE":
        raise RuntimeError("Unexpected collaboration grant scope or state.")
    grant_path = grants + "/" + grant["id"]
    if shipping_client:
        config = options()
        client_token("maritime-shipping-line", secrets.token_hex(32), 401)
        service = client_token("maritime-shipping-line", config["MARITIME_SHIPPING_CLIENT_SECRET"])
        wrong_audience = client_token("maritime-service-dev", config["MARITIME_SERVICE_CLIENT_SECRET"])
        recipient = "/" + target["id"] + "/members"
        enrolled = api("POST", recipient, 201, admin, {
            "subject": subject_of(member), "role": "CUSTOMER",
            "validFrom": request["validFrom"], "validUntil": request["validUntil"],
        })
        api("POST", recipient + "/" + enrolled["id"] + "/accept", 200, member)
        decision = "http://127.0.0.1:8082/internal/v1/collaboration/decision"
        scope = {"grantor": organization["id"], "recipient": target["id"],
                 "permission": request["permission"], "resourceType": request["resourceType"],
                 "resourceId": str(uuid4())}
        api("POST", "", 403, wrong_audience, scope, base=decision, actor=member)
        api("POST", "", 403, member, scope, base=decision, actor=member)
        api("GET", "", 403, service)
        if api("POST", "", 200, service, scope, base=decision, actor=member) != {"allowed": True}:
            raise RuntimeError("The live service token could not resolve the valid collaboration grant.")
    api("DELETE", grant_path, 204, admin)
    if shipping_client:
        if api("POST", "", 200, service, scope, base=decision, actor=member) != {"allowed": False}:
            raise RuntimeError("The revoked grant still authorized the live service token.")
        api("DELETE", recipient + "/" + enrolled["id"], 204, admin)
        print("PASS client credentials, invalid secret, wrong audience, and live collaboration decision")
    if api("GET", grant_path, 200, admin)["status"] != "REVOKED":
        raise RuntimeError("The collaboration grant was not revoked.")
    api("DELETE", path, 204, admin)
    print("PASS live collaboration creation, scope and revocation")


def run(check_profile=False, check_grants=False, shipping_client=False):
    deadline = time.monotonic() + 90
    while True:
        try:
            with build_opener().open(REALM + "/.well-known/openid-configuration", timeout=5) as response:
                if json.load(response)["issuer"] != REALM:
                    raise RuntimeError("Unexpected realm issuer.")
            break
        except URLError:
            if time.monotonic() >= deadline:
                raise RuntimeError("Local Keycloak did not become ready.") from None
            time.sleep(2)

    config = options()
    admin = login("synthetic-admin", config["MARITIME_DEV_ADMIN_PASSWORD"])
    member = login("synthetic-member", config["MARITIME_DEV_MEMBER_PASSWORD"])
    subject = subject_of(member)
    api("GET", "", 401)
    api("POST", "", 403, member, {"name": "Synthetic Forbidden", "type": "PORT_OPERATOR"})
    organization = api("POST", "", 201, admin,
                       {"name": "Synthetic Security Check " + secrets.token_hex(4), "type": "PORT_OPERATOR"})
    root = "/" + organization["id"]
    api("GET", root, 404, member)
    now = datetime.now(timezone.utc)
    membership = api("POST", root + "/members", 201, admin, {
        "subject": subject, "role": "PORT_ADMIN", "validFrom": (now - timedelta(minutes=1)).isoformat(),
        "validUntil": (now + timedelta(minutes=10)).isoformat(),
    })
    invitation = root + "/members/" + membership["id"]
    api("POST", invitation + "/accept", 200, member)
    api("GET", root + "/access", 200, member)
    if check_profile:
        api("GET", "", 401, base=PROFILE)
        profile = api("GET", "", (200, 404), member, base=PROFILE)
        if profile is None:
            profile = api("PUT", "", 200, member,
                          {"displayName": "Synthetic Member", "active": True}, base=PROFILE)
        trace_id = secrets.token_hex(16)
        prefs = api("PUT", "/preferences", 200, member, {
            "language": "da-DK", "timeZone": "Europe/Copenhagen", "theme": "DARK",
            "notificationsEnabled": True, "version": profile["version"],
            "defaultOrganization": organization["id"],
        }, base=PROFILE, trace_id=trace_id)
        if prefs["defaultOrganization"] != organization["id"]:
            raise RuntimeError("Profile did not save its authorized default organization.")
    if check_grants or shipping_client:
        check_collaboration(admin, member, organization, root, now, shipping_client)
    api("POST", root + "/suspend", 200, admin)
    api("GET", root + "/access", 404, member)
    api("POST", root + "/activate", 200, admin)
    api("GET", root + "/access", 200, member)
    api("DELETE", invitation, 204, admin)
    api("GET", root + "/access", 404, member)
    if check_profile:
        prefs = api("GET", "/preferences", 200, member, base=PROFILE)
        if prefs["defaultOrganization"] is not None:
            raise RuntimeError("A revoked organization remains visible as a default preference.")
        print("PASS profile provisioning, live preference validation and same-token revocation")
        print(f"Profile-to-organization trace ID {trace_id}")
    print("PASS Keycloak PKCE login, platform role, membership, suspension and same-token revocation")


if __name__ == "__main__":
    try:
        run(check_profile="--profile" in sys.argv, check_grants="--grants" in sys.argv,
            shipping_client="--shipping-client" in sys.argv)
    except (RuntimeError, URLError, KeyError) as error:
        sys.exit(f"FAIL {error}")
