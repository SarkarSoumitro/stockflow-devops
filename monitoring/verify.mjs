// Run via Docker as described in README.md. Only read endpoints and public API probes.
import assert from "node:assert/strict";
const auth = "Basic " + Buffer.from("admin:" + process.env.GRAFANA_PASSWORD).toString("base64");
async function read(url) {
  const response = await fetch("http://" + url, {
    headers: url.startsWith("grafana:") ? {Authorization: auth} : {},
    signal: AbortSignal.timeout(10000)
  });
  assert.ok(response.ok, url + " returned " + response.status);
  return response.json();
}
const api = "grafana:3000/api/";
const prom = async query => (await read("prometheus:9090/api/v1/query?query=" + encodeURIComponent(query))).data.result;
const targets = (await read("prometheus:9090/api/v1/targets")).data.activeTargets;
assert.ok(targets.length >= 8);
for(const t of targets) assert.equal(t.health, "up", t.labels.instance + " " + t.lastError);
console.log("Healthy targets", targets.length);
const boards = (await read(api+"search")).filter(row=>row.uid.startsWith("sf-"));
assert.equal(boards.length,7);
for(const board of boards) {
  const {dashboard} = await read(api+"dashboards/uid/"+board.uid);
  for(const panel of dashboard.panels) {
    for(const target of panel.targets) {
      if(panel.type==="timeseries") await prom(target.expr);
      if(panel.type==="table") await read("tempo:3200/api/search?q="+encodeURIComponent(target.query));
      if(panel.type==="logs") await read("loki:3100/loki/api/v1/query_range?query="+encodeURIComponent(target.expr));
    }
  }
  console.log("Queries OK",board.uid);
}
for(const metric of ["stockflow_database_up","stockflow_inventory_products","jvm_memory_used_bytes","hikaricp_connections_active","node_memory_MemTotal_bytes","container_memory_working_set_bytes"]) {
  assert.ok((await prom(metric)).length,metric+" missing");
}
for(const uid of ["metrics","logs","traces"]) {
  const health=await read(api+"datasources/uid/"+uid+"/health");
  assert.equal(health.status,"OK",uid);
}
const query = '{service_name="stockflow"} |= "/api/v1/health"';
const logs = (await read("loki:3100/loki/api/v1/query_range?query="+encodeURIComponent(query))).data.result;
assert.ok(logs.length,"Call /api/v1/health and wait for log delivery");
const event=JSON.parse(logs[0].values[0][1]);
assert.match(event.request_id,/^[a-f0-9]{32}$/);
const trace=await read("tempo:3200/api/traces/"+event.request_id);
const spans=trace.batches.flatMap(x=>x.scopeSpans.flatMap(y=>y.spans.map(z=>z.name)));
for(const name of ["GET /api/v1/health","Auth.health","PostgreSQL query"]) assert.ok(spans.includes(name), name);
console.log("Correlated request, handler and SQL",event.request_id);
