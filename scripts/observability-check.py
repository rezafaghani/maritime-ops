"""Exercise the local shipping-line API and verify the resulting telemetry."""
import json
import secrets
import sys
import time
from urllib.error import URLError
from urllib.parse import urlencode
from urllib.request import Request, urlopen

API = "http://127.0.0.1:8080"
PROMETHEUS = "http://127.0.0.1:9090"
LOKI = "http://127.0.0.1:3100"
TEMPO = "http://127.0.0.1:3200"
GRAFANA = "http://127.0.0.1:3000"
PATH = "/api/v1/shipping-lines"


def call(url, query=None, headers=None, body=None):
    if query:
        url += "?" + urlencode(query)
    with urlopen(Request(url, data=body, headers=headers or {}), timeout=5) as response:
        return response.status, response.headers, json.load(response)


def wait_for(label, check):
    deadline = time.monotonic() + 75
    last_error = "no matching result"
    while time.monotonic() < deadline:
        try:
            if check():
                print(f"PASS {label}", flush=True)
                return
        except (URLError, ValueError, TimeoutError) as error:
            last_error = str(error)
        time.sleep(2)
    raise RuntimeError(f"{label}: {last_error}")


def metric(query):
    response = call(PROMETHEUS + "/api/v1/query", {"query": query})[2]
    return response["status"] == "success" and response["data"]["result"]


def run():
    wait_for("shipping-line database health", lambda: call(API + "/actuator/health")[2]["status"] == "UP")
    trace_id = secrets.token_hex(16)
    code = "OBS" + secrets.token_hex(4).upper()
    body = json.dumps({"code": code, "profile": {"name": "Synthetic Telemetry Check"}}).encode()
    status, headers, created = call(API + PATH, headers={
        "Content-Type": "application/json",
        "traceparent": f"00-{trace_id}-{secrets.token_hex(8)}-01",
    }, body=body)
    if status != 201 or call(API + headers["Location"])[2] != created:
        raise RuntimeError("The synthetic shipping line could not be created and retrieved.")
    print(f"PASS registered and retrieved {code} at {headers['Location']}", flush=True)

    wait_for("Prometheus target and HTTP metrics", lambda: metric('up{job="shipping-line-service"} == 1')
             and metric('http_server_requests_seconds_count{method="POST",uri="/api/v1/shipping-lines",status="201"} > 0'))

    def correlated_log():
        response = call(LOKI + "/loki/api/v1/query_range", {
            "query": '{service_name="shipping-line-service"} |= "' + trace_id + '"',
            "start": str(time.time_ns() - 10 * 60 * 1_000_000_000),
            "limit": 20,
        })[2]
        for stream in response["data"]["result"]:
            for _, line, *_ in stream["values"]:
                entry = json.loads(line)
                if (entry.get("traceId") == trace_id and entry.get("spanId")
                        and entry.get("message") == "Shipping line registered"):
                    return True
        return False

    wait_for("Loki JSON log with matching trace and span identifiers", correlated_log)
    wait_for("Tempo OTLP trace with the same trace identifier",
             lambda: trace_id in json.dumps(call(TEMPO + "/api/traces/" + trace_id,
                                                 headers={"Accept": "application/json"})[2]).lower()
             or bool(call(TEMPO + "/api/traces/" + trace_id, headers={"Accept": "application/json"})[2].get("batches")))

    def provisioned_dashboard():
        dashboard = call(GRAFANA + "/api/dashboards/uid/maritime-shipping-line")[2]["dashboard"]
        data_sources = {item["uid"] for item in call(GRAFANA + "/api/datasources")[2]}
        proxy = call(GRAFANA + "/api/datasources/proxy/uid/prometheus/api/v1/query",
                     {"query": 'up{job="shipping-line-service"} == 1'})[2]
        return bool(dashboard["panels"] and {"prometheus", "loki", "tempo"} <= data_sources
                    and proxy["data"]["result"])

    wait_for("Grafana dashboard, data sources and live metrics proxy", provisioned_dashboard)
    required_alerts = {"ShippingLineServiceUnavailable", "ShippingLineHighErrorRate", "ShippingLineHighMeanLatency"}

    def rules_evaluated():
        groups = call(PROMETHEUS + "/api/v1/rules")[2]["data"]["groups"]
        return required_alerts <= {rule["name"] for group in groups for rule in group["rules"]
                                   if rule["health"] == "ok" and rule["lastEvaluation"] != "0001-01-01T00:00:00Z"}

    wait_for("Prometheus evaluated service alerts", rules_evaluated)
    print(f"Correlated trace ID {trace_id}")


if __name__ == "__main__":
    try:
        run()
    except (RuntimeError, URLError) as error:
        sys.exit(f"FAIL {error}")
