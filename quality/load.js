import http from "k6/http";
import { check, sleep } from "k6";

export const options = {
  vus: 3,
  duration: "15s",
  thresholds: {
    checks: ["rate==1"],
    http_req_failed: ["rate==0"],
    http_req_duration: ["p(95)<1500"],
  },
};

const base = "http://frontend/api/v1/";
export function setup() {
  const login = http.post(base + "auth/login", JSON.stringify({
    email: "browser@example.test", password: "Local-test-only-829!",
  }), { headers: { "Content-Type": "application/json", "X-StockFlow": "1" } });
  if (login.status !== 200 || !login.json("accessToken")) throw Error("Test login failed");
  return login.json("accessToken");
}

export default function (token) {
  const result = http.get(base + "dashboard", {
    headers: { Authorization: "Bearer " + token, "X-StockFlow": "1" },
  });
  check(result, { "dashboard includes units": r => r.status === 200 && typeof r.json("units") === "number" });
  sleep(0.5);
}
