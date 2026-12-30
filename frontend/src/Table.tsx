import { useState, useEffect, useRef, type ReactNode } from "react";
import { useQuery } from "@tanstack/react-query";
import { ChevronLeft, ChevronRight, Plus, Search } from "lucide-react";
import {
  api,
  all,
  label,
  message,
  notify,
  format,
  currency,
  client,
  useData,
  type Page,
  type Row,
  type User,
} from "./api";
import { fields, isOrder, refs, reports, titles } from "./fields";
import { Form, type Line } from "./Form";
export function Dialog({
  title,
  close,
  children,
}: {
  title: string;
  close: () => void;
  children: ReactNode;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    ref.current?.showModal();
  }, []);
  return (
    <dialog ref={ref} onCancel={close}>
      <div className="flex justify-between items-center mb-5">
        <h2>{title}</h2>
        <button onClick={close} aria-label="Close">
          ×
        </button>
      </div>
      {children}
    </dialog>
  );
}
export function Grid({
  rows,
  sort,
  open,
}: {
  rows: Row[];
  sort?: (key: string) => void;
  open?: (r: Row) => void;
}) {
  if (!rows.length) return <p className="empty">No records found</p>;
  const keys = Object.keys(rows[0]).filter(
    (k) =>
      ![
        "id",
        "updated_at",
        "created_at",
        "notes",
        "description",
        "request_id",
        "created_by",
        "performed_by",
        "kind",
      ].includes(k) && !k.endsWith("_id"),
  );
  if (rows[0].created_at) keys.push("created_at");
  return (
    <div className="scroll">
      <table>
        <thead>
          <tr>
            {open && <th />}
            {keys.map((k) => (
              <th key={k}>
                {sort ? (
                  <button onClick={() => sort(k)}>{label(k)} ↕</button>
                ) : (
                  label(k)
                )}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map((r, i) => (
            <tr key={i}>
              {open && (
                <td>
                  <button className="link" onClick={() => open(r)}>
                    View
                  </button>
                </td>
              )}
              {keys.map((k) => (
                <td key={k}>
                  {["status", "active", "type"].includes(k) ? (
                    <span className="badge" data-state={String(r[k])}>
                      {format(k, r[k])}
                    </span>
                  ) : (
                    format(k, r[k])
                  )}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
function Filter({
  name,
  options,
  value,
  change,
}: {
  name: string;
  options?: string[];
  value: string;
  change: (v: string) => void;
}) {
  const q = useQuery({
    queryKey: ["filter", name],
    queryFn: () => all(refs[name]),
    enabled: !options,
  });
  return (
    <select
      aria-label={name}
      value={value}
      onChange={(e) => change(e.target.value)}
    >
      <option value="">All {label(name.replace("_id", ""))}</option>
      {options
        ? options.map((x) => <option key={x}>{x}</option>)
        : q.data?.map((x) => (
            <option key={String(x.id)} value={String(x.id)}>
              {x.name}
            </option>
          ))}
    </select>
  );
}
async function csv(path: string, params: Row) {
  try {
    const rows = await all(path, params);
    if (!rows.length) return notify("No data to export");
    const esc = (v: unknown) => {
      const s = String(v ?? "");
      return (
        '"' + (/^[\s=+@-]/.test(s) ? "'" : "") + s.replaceAll('"', '""') + '"'
      );
    };
    const keys = Object.keys(rows[0]);
    const lines = [keys, ...rows.map((r) => keys.map((k) => r[k]))];
    const a = document.createElement("a");
    a.href = URL.createObjectURL(
      new Blob([lines.map((row) => row.map(esc).join(",")).join("\r\n")], {
        type: "text/csv",
      }),
    );
    a.download = path.replace("/", "-") + ".csv";
    a.click();
    setTimeout(() => URL.revokeObjectURL(a.href), 1000);
  } catch (e) {
    notify(message(e));
  }
}
export function List({
  kind,
  user,
  fixed = {},
  nested = false,
}: {
  kind: string;
  user: User;
  fixed?: Row;
  nested?: boolean;
}) {
  const [report, choose] = useState("daily"),
    [search, find] = useState(""),
    [params, set] = useState<Row>({}),
    [view, select] = useState<Row>(),
    [adding, add] = useState(false);
  const reportMode = kind === "reports",
    inventory = ["inventory", "alerts"].includes(kind);
  const path = reportMode
    ? "reports/" + report
    : inventory
      ? "inventory"
      : kind;
  const filters = {
    ...params,
    ...fixed,
    ...(kind === "alerts" ? { status: "alerts" } : {}),
  };
  const q = useData<Page>(path, filters);
  const allowed = user.role !== "STAFF" || isOrder(kind);
  const canAdd =
    fields[kind] &&
    allowed &&
    (kind !== "warehouses" || user.role === "ADMIN") &&
    !nested;
  const update = (k: string, v: string) =>
    set((p) => ({ ...p, page: 0, [k]: v }));
  useEffect(() => {
    const t = setTimeout(() => set((p) => ({ ...p, page: 0, q: search })), 300);
    return () => clearTimeout(t);
  }, [search]);
  const page = Number(params.page ?? 0),
    total = q.data?.total ?? 0;
  const filter = (k: string, opts?: string[]) =>
    fixed[k] ? null : (
      <Filter
        name={k}
        value={String(params[k] ?? "")}
        options={opts}
        change={(v) => update(k, v)}
      />
    );
  const stockReport = [
    "warehouse",
    "inventory",
    "valuation",
    "low",
    "out",
  ].includes(report);
  return (
    <section className="panel">
      <div className="tools">
        {reportMode && (
          <select
            aria-label="Report"
            value={report}
            onChange={(e) => {
              choose(e.target.value);
              set({});
              find("");
            }}
          >
            {reports.map((r) => (
              <option key={r} value={r}>
                {titles[r] ?? label(r)}
              </option>
            ))}
          </select>
        )}
        <label className="search">
          <Search size={16} />
          <input
            aria-label="Search"
            value={search}
            placeholder="Search records"
            onChange={(e) => find(e.target.value)}
          />
        </label>
        {(inventory ||
          reportMode ||
          isOrder(kind) ||
          ["transfers", "stock-movements"].includes(kind)) &&
          filter("warehouse_id")}
        {(inventory ||
          reportMode ||
          ["stock-movements", "transfers"].includes(kind)) &&
          filter("product_id")}
        {(inventory || reportMode || kind === "products") &&
          filter("category_id")}
        {kind === "purchases" && filter("supplier_id")}
        {kind === "sales" && filter("customer_id")}
        {kind === "stock-movements" &&
          filter("type", [
            "SALE_OUT",
            "PURCHASE_IN",
            "MANUAL_IN",
            "MANUAL_OUT",
            "OPENING_BALANCE",
            "TRANSFER_IN",
            "TRANSFER_OUT",
          ])}
        {isOrder(kind) &&
          filter("status", [
            "DRAFT",
            "CONFIRMED",
            kind === "sales" ? "COMPLETED" : "RECEIVED",
            "CANCELLED",
          ])}
        {kind === "inventory" &&
          filter("status", ["IN_STOCK", "LOW_STOCK", "OUT_OF_STOCK"])}
        {fields[kind]?.includes("active") &&
          filter("active", ["true", "false"])}
        {((reportMode && !stockReport) ||
          isOrder(kind) ||
          ["transfers", "stock-movements", "invoices"].includes(kind)) &&
          ["from", "to"].map((x) => (
            <label key={x}>
              {label(x)}
              <input
                type="date"
                value={String(params[x] ?? "")}
                onChange={(e) => update(x, e.target.value)}
              />
            </label>
          ))}
        {reportMode && (
          <>
            <button onClick={() => csv(path, filters)}>Export CSV</button>
            <button onClick={() => window.print()}>Print page</button>
          </>
        )}
        {canAdd && (
          <button className="primary" onClick={() => add(true)}>
            <Plus size={16} />
            {isOrder(kind) ? "New draft" : "Add new"}
          </button>
        )}
      </div>
      {reportMode && (
        <h3>
          {titles[report] ?? label(report)} · {currency} · Inventory value is an
          estimate
        </h3>
      )}
      {q.error ? (
        <p role="alert">
          {message(q.error)} <button onClick={() => q.refetch()}>Retry</button>
        </p>
      ) : !q.data ? (
        <div className="loading">Loading records…</div>
      ) : (
        <Grid
          rows={q.data.items}
          open={
            reportMode || nested || (inventory && user.role === "STAFF")
              ? undefined
              : select
          }
          sort={(k) =>
            set({
              ...params,
              page: 0,
              sort: k,
              direction:
                params.sort === k && params.direction === "asc"
                  ? "desc"
                  : "asc",
            })
          }
        />
      )}
      <footer>
        {total} records · Page {page + 1} of{" "}
        {Math.max(1, Math.ceil(total / 20))}
        <button
          aria-label="Previous"
          disabled={!page}
          onClick={() => set({ ...params, page: page - 1 })}
        >
          <ChevronLeft size={16} />
        </button>
        <button
          aria-label="Next"
          disabled={(page + 1) * 20 >= total}
          onClick={() => set({ ...params, page: page + 1 })}
        >
          <ChevronRight size={16} />
        </button>
      </footer>
      {adding && (
        <Dialog title={"New · " + label(kind)} close={() => add(false)}>
          <Form kind={kind} done={() => add(false)} />
        </Dialog>
      )}
      {view && (
        <Dialog title={label(kind)} close={() => select(undefined)}>
          {inventory ? (
            <Form
              kind="minimum"
              initial={view}
              done={() => select(undefined)}
            />
          ) : (
            <Details
              kind={kind}
              user={user}
              id={Number(view.id)}
              close={() => select(undefined)}
            />
          )}
        </Dialog>
      )}
    </section>
  );
}
type RecordData = Row & { items?: Array<Line & Row>; data?: RecordData };
function Details({
  kind,
  user,
  id,
  close,
}: {
  kind: string;
  user: User;
  id: number;
  close: () => void;
}) {
  const path = kind + "/" + id,
    q = useData<RecordData>(path),
    [edit, set] = useState(false),
    [failure, fail] = useState(""),
    [busy, wait] = useState(false);
  if (q.error) return <p role="alert">{message(q.error)}</p>;
  if (!q.data) return <p>Loading…</p>;
  const invoice = kind === "invoices",
    r = q.data.data ?? q.data;
  const manager = user.role !== "STAFF",
    order = isOrder(kind);
  async function act(action: string) {
    if (!confirm(label(action) + " this record?")) return;
    wait(true);
    try {
      if (action === "delete") await api.delete(path);
      else await api.post(path + "/" + action);
      await client.invalidateQueries();
      notify("Record updated");
      close();
    } catch (e) {
      fail(message(e));
    } finally {
      wait(false);
    }
  }
  if (edit)
    return <Form kind={kind} initial={r} items={r.items} done={close} />;
  const pairs = Object.entries(r as Row).filter(
    ([k, v]) =>
      v != null &&
      !["items", "id", "kind", "request_id"].includes(k) &&
      !k.endsWith("_id"),
  );
  const related: Record<string, string> = {
    categories: "products",
    customers: "sales",
    suppliers: "purchases",
    warehouses: "inventory",
    products: "inventory",
  };
  const key = Object.keys(refs).find((k) => refs[k] === kind);
  const invoiceNo = String(q.data.number);
  async function download() {
    try {
      const { jsPDF } = await import("jspdf"),
        { autoTable } = await import("jspdf-autotable");
      const doc = new jsPDF();
      doc.text("StockFlow   /   " + invoiceNo, 14, 18);
      autoTable(doc, {
        startY: 26,
        body: pairs.map(([k, v]) => [
          label(k),
          format(k, v).replace("৳", "BDT "),
        ]),
      });
      autoTable(doc, {
        head: [["Product", "SKU", "Units", "Price", "Line total"]],
        body: (r.items ?? []).map((l) => [
          String(l.name),
          String(l.sku),
          l.quantity,
          l.price,
          String(l.line_total),
        ]),
      });
      doc.save(invoiceNo + ".pdf");
    } catch (e) {
      fail(message(e));
    }
  }
  return (
    <>
      {failure && <p role="alert">{failure}</p>}
      {invoice && (
        <>
          <h2>StockFlow · {invoiceNo}</h2>
          <button onClick={() => window.print()}>Print</button>
          <button onClick={download}>Download PDF</button>
        </>
      )}
      <dl>
        {pairs.map(([k, v]) => (
          <div key={k}>
            <dt>{label(k)}</dt>
            <dd>{format(k, v)}</dd>
          </div>
        ))}
      </dl>
      {r.items && <Grid rows={r.items} />}
      <div className="tools">
        {manager &&
          fields[kind] &&
          kind !== "transfers" &&
          (kind !== "users" || id !== user.id) &&
          (kind !== "warehouses" || user.role === "ADMIN") &&
          (!order || r.status === "DRAFT") && (
            <button onClick={() => set(true)}>Edit</button>
          )}
        {manager && ["categories", "products"].includes(kind) && (
          <button disabled={busy} onClick={() => act("delete")}>
            Delete
          </button>
        )}
        {manager &&
          order &&
          ["CONFIRMED", "DRAFT"].includes(String(r.status)) &&
          [
            r.status === "DRAFT"
              ? "confirm"
              : kind === "sales"
                ? "complete"
                : "receive",
            "cancel",
          ].map((a) => (
            <button
              key={a}
              className="primary"
              disabled={busy}
              onClick={() => act(a)}
            >
              {label(a)}
            </button>
          ))}
      </div>
      {related[kind] && key && (
        <>
          <h3>{label(related[kind])}</h3>
          <List nested kind={related[kind]} user={user} fixed={{ [key]: id }} />
          {manager && ["products", "warehouses"].includes(kind) && (
            <>
              <h3>Movements</h3>
              <List
                nested
                kind="stock-movements"
                user={user}
                fixed={{ [key]: id }}
              />
            </>
          )}
        </>
      )}
    </>
  );
}
