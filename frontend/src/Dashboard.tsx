import {
  BarChart,
  Bar,
  CartesianGrid,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
  Legend,
} from "recharts";
import { label, format, message, useData, type Row } from "./api";
import { Grid } from "./Table";
type Board = Record<string, Row[] | number>;
const charts = [
  ["trends", "date", "sales", "purchases"],
  ["top", "product", "units"],
  ["locations", "warehouse", "units"],
  ["mix", "name", "products"],
  ["movement", "date", "units"],
];
export function Dashboard() {
  const q = useData<Board>("dashboard");
  if (q.error) return <p role="alert">{message(q.error)}</p>;
  if (!q.data) return <div className="loading">Loading dashboard…</div>;
  const data = q.data;
  return (
    <>
      <div className="stats">
        {Object.entries(data)
          .filter(([, v]) => typeof v === "number")
          .map(([k, v]) => (
            <div className="panel" key={k}>
              <small>{label(k)}</small>
              <strong
                className={
                  k === "out_of_stock"
                    ? "danger"
                    : k === "low_stock"
                      ? "warn"
                      : ""
                }
              >
                {format(k, v as number)}
              </strong>
            </div>
          ))}
      </div>
      <div className="charts">
        {charts.map(([k, x, ...ys], i) => (
          <section key={k} className="panel">
            <h3>
              {
                [
                  "Sales vs purchases · 30 days",
                  "Top sellers",
                  "Units by warehouse",
                  "Products by category",
                  "Movement volume",
                ][i]
              }
            </h3>
            {(data[k] as Row[]).length ? (
              <ResponsiveContainer width="100%" height={230}>
                <BarChart data={data[k] as Row[]}>
                  <CartesianGrid vertical={false} stroke="#9baac433" />
                  <XAxis dataKey={x} fontSize={11} />
                  <YAxis width={55} fontSize={11} />
                  <Tooltip contentStyle={{ color: "#152842" }} />
                  <Legend />
                  {ys.map((y, j) => (
                    <Bar
                      key={y}
                      dataKey={y}
                      fill={j ? "#0ba98c" : "#3676ee"}
                      radius={[4, 4, 0, 0]}
                    />
                  ))}
                </BarChart>
              </ResponsiveContainer>
            ) : (
              <p className="empty">No transactions yet</p>
            )}
          </section>
        ))}
        {["warnings", "sales", "purchases", "stock-movements", "activities"]
          .filter((k) => data[k])
          .map((k) => (
            <section className="panel" key={k}>
              <h3>
                {k === "warnings" ? "Stock warnings" : "Recent " + label(k)}
              </h3>
              <Grid rows={data[k] as Row[]} />
            </section>
          ))}
      </div>
    </>
  );
}
