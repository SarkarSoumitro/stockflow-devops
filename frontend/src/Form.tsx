import { useState, type FormEvent } from "react";
import { useQuery } from "@tanstack/react-query";
import { fields, refs, names, isOrder } from "./fields";
import {
  api,
  all,
  client,
  label,
  message,
  money,
  notify,
  today,
  useData,
  type Row,
  type Page,
} from "./api";
export type Line = { product_id: number; quantity: number; price: number };
function Lookup({
  source,
  value,
  change,
  optional = false,
}: {
  source: string;
  value: string;
  change: (v: string) => void;
  optional?: boolean;
}) {
  const query = useQuery({
    queryKey: ["options", source],
    queryFn: () =>
      all(source, { active: true, sort: "name", direction: "asc" }),
  });
  if (query.error) return <span role="alert">{message(query.error)}</span>;
  return (
    <select
      required={!optional}
      value={value}
      onChange={(e) => change(e.target.value)}
    >
      <option value="">{optional ? "Walk-in" : "Select…"}</option>
      {query.data?.map((x) => (
        <option key={String(x.id)} value={String(x.id)}>
          {x.name}
          {x.sku ? " · " + x.sku : ""}
        </option>
      ))}
    </select>
  );
}
function Item({
  line,
  warehouse,
  sale,
  update,
  remove,
}: {
  line: Line;
  warehouse: number;
  sale: boolean;
  update: (l: Line) => void;
  remove: () => void;
}) {
  const q = useData<Page>(
    "inventory",
    { product_id: line.product_id, warehouse_id: warehouse },
    !!warehouse && !!line.product_id,
  );
  const products = client.getQueryData<Row[]>(["options", "products"]);
  return (
    <div className="line">
      <label>
        Product
        <Lookup
          source="products"
          value={String(line.product_id || "")}
          change={(id) => {
            const product = (
              products ?? client.getQueryData<Row[]>(["options", "products"])
            )?.find((x) => x.id === Number(id));
            update({
              ...line,
              product_id: Number(id),
              price: Number(
                product?.[sale ? "selling_price" : "purchase_price"] ?? 0,
              ),
            });
          }}
        />
      </label>
      <label>
        Units
        <input
          type="number"
          required
          min="1"
          value={line.quantity || ""}
          onChange={(e) =>
            update({ ...line, quantity: Number(e.target.value) })
          }
        />
      </label>
      <label>
        Unit price
        <input
          type="number"
          required
          min="0"
          step=".01"
          value={line.price}
          onChange={(e) => update({ ...line, price: Number(e.target.value) })}
        />
      </label>
      <button type="button" onClick={remove} aria-label="Remove item">
        ×
      </button>
      <small>
        Available {q.data?.items[0]?.quantity ?? "—"} ·{" "}
        {money(line.price * line.quantity)}
      </small>
    </div>
  );
}
export function Form({
  kind,
  initial = {},
  items,
  done,
}: {
  kind: string;
  initial?: Row;
  items?: Line[];
  done: () => void;
}) {
  const [values, set] = useState<Row>({
    active: true,
    date: today(),
    role: "STAFF",
    type: "MANUAL_IN",
    discount: 0,
    tax: 0,
    ...initial,
  });
  const blank = { product_id: 0, quantity: 1, price: 0 };
  const [lines, change] = useState<Line[]>(items ?? [blank]);
  const [requestId] = useState(() => crypto.randomUUID());
  const [busy, wait] = useState(false),
    [error, fail] = useState("");
  const order = isOrder(kind),
    edit = !!initial.id;
  const total =
    lines.reduce((n, l) => n + l.quantity * l.price, 0) +
    Number(values.tax) -
    Number(values.discount);
  async function submit(e: FormEvent) {
    e.preventDefault();
    fail("");
    if (
      order &&
      (!lines.length ||
        total < 0 ||
        new Set(lines.map((x) => x.product_id)).size !== lines.length)
    ) {
      fail("Add unique products and verify totals");
      return;
    }
    const data: Record<string, unknown> = {};
    for (const k of fields[kind]) {
      if (edit && kind === "users" && k === "password") continue;
      const v = values[k];
      data[k] =
        v === "" || v == null
          ? null
          : refs[k] ||
              [
                "quantity",
                "minimum",
                "minimum_override",
                "discount",
                "tax",
                "purchase_price",
                "selling_price",
              ].includes(k)
            ? Number(v)
            : v;
    }
    if (order)
      data.items = lines.map(({ product_id, quantity, price }) => ({
        product_id,
        quantity,
        price,
      }));
    if (kind === "transfers") data.request_id = requestId;
    if (kind === "stock-out") data.type = "MANUAL_OUT";
    const path =
      kind === "profile"
        ? "auth/me"
        : kind === "minimum"
          ? "inventory/minimum"
          : kind.startsWith("stock-")
            ? "adjustments"
            : kind + (edit ? "/" + initial.id : "");
    wait(true);
    try {
      await api.request({
        method:
          edit || kind === "profile" || kind === "minimum" ? "PUT" : "POST",
        url: path,
        data,
      });
      await client.invalidateQueries();
      notify("Changes saved");
      done();
    } catch (err) {
      fail(message(err));
    } finally {
      wait(false);
    }
  }
  return (
    <form onSubmit={submit}>
      <div className="gridform">
        {fields[kind].map((k) => {
          if (k === "password" && kind === "users" && edit) return null;
          const v = String(values[k] ?? ""),
            changeValue = (val: string | boolean) =>
              set({ ...values, [k]: val });
          const number = [
            "quantity",
            "minimum",
            "minimum_override",
            "purchase_price",
            "selling_price",
            "tax",
            "discount",
          ].includes(k);
          const password = k.toLowerCase().includes("password");
          const required =
            ["name", "sku", "unit", "code", "reason", "date"].includes(k) ||
            (number && k !== "minimum_override") ||
            kind === "users";
          return (
            <label key={k}>
              {names[k] ?? label(k)}
              {refs[k] ? (
                <Lookup
                  source={refs[k]}
                  value={v}
                  optional={k === "customer_id"}
                  change={changeValue}
                />
              ) : k === "active" ? (
                <select
                  value={v}
                  onChange={(e) => changeValue(e.target.value === "true")}
                >
                  <option value="true">Active</option>
                  <option value="false">Inactive</option>
                </select>
              ) : k === "role" || k === "type" ? (
                <select value={v} onChange={(e) => changeValue(e.target.value)}>
                  {(k === "role"
                    ? ["ADMIN", "MANAGER", "STAFF"]
                    : ["OPENING_BALANCE", "MANUAL_IN"]
                  ).map((x) => (
                    <option key={x}>{x}</option>
                  ))}
                </select>
              ) : (
                <input
                  type={
                    password
                      ? "password"
                      : number
                        ? "number"
                        : k === "email"
                          ? "email"
                          : ["date", "expected"].includes(k)
                            ? "date"
                            : "text"
                  }
                  value={v}
                  minLength={k === "password" ? 12 : undefined}
                  required={required}
                  min={number ? (k === "quantity" ? 1 : 0) : undefined}
                  step={
                    number && /price|tax|discount/.test(k) ? ".01" : undefined
                  }
                  onChange={(e) => changeValue(e.target.value)}
                />
              )}
            </label>
          );
        })}
      </div>
      {order && (
        <>
          <h3>Order items</h3>
          {lines.map((l, i) => (
            <Item
              key={i}
              line={l}
              sale={kind === "sales"}
              warehouse={Number(values.warehouse_id)}
              update={(x) => change(lines.map((a, j) => (j === i ? x : a)))}
              remove={() => change(lines.filter((_, j) => j !== i))}
            />
          ))}
          <button type="button" onClick={() => change([...lines, blank])}>
            + Add item
          </button>
          <h3>Estimated total · {money(total)}</h3>
        </>
      )}
      {kind === "minimum" && <p>Current minimum {initial.minimum}. Leave the override blank to use the product default.</p>}
      {kind === "users" && !edit && <p>Use at least 12 characters and no more than 72 bytes for the password.</p>}
      {kind === "profile" && (
        <p>Leave both password fields blank to keep your password.</p>
      )}
      {error && <p role="alert">{error}</p>}
      <button className="primary mt-4" disabled={busy}>
        {busy ? "Saving…" : order ? "Save draft" : "Save changes"}
      </button>
    </form>
  );
}
