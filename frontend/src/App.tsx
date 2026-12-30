import { useEffect, useState } from "react";
import { NavLink, Navigate, useLocation } from "react-router-dom";
import { useForm } from "react-hook-form";
import { z } from "zod";
import { zodResolver } from "@hookform/resolvers/zod";
import {
  Boxes,
  Menu,
  Moon,
  Sun,
  ChevronRight,
  Package,
  LayoutDashboard,
  Warehouse,
  Users,
  ChartColumn,
  Receipt,
  LogOut,
  ArrowRight,
} from "lucide-react";
import {
  client,
  api,
  label,
  message,
  refresh,
  session,
  useData,
  type Page,
  type User,
} from "./api";
import { lazy, Suspense } from "react";
const Dashboard = lazy(() => import("./Dashboard").then(m => ({default:m.Dashboard})));
import { List } from "./Table";
import { Form } from "./Form";
import { titles } from "./fields";
const schema = z.object({
  email: z.string().email(),
  password: z.string().min(1),
});
export function Login({ done }: { done: (user: User) => void }) {
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm({ resolver: zodResolver(schema) });
  const [error, fail] = useState("");
  return (
    <div className="login">
      <section>
        <Logo />
        <h1>Warehouse workspace</h1>
        <p>Manage stock, orders and transfers across locations.</p>
      </section>
      <form
        className="panel"
        onSubmit={handleSubmit(async (values) => {
          try {
            const { data } = await api.post("auth/login", values);
            session(data);
            done(data.user);
          } catch (e) {
            fail(message(e));
          }
        })}
        noValidate
      >
        <h2>Sign in</h2>
        <p>Use your StockFlow account</p>
        <label>
          Email
          <input autoComplete="username" type="email" {...register("email")} />
        </label>
        {errors.email && <p role="alert">Enter a valid email</p>}
        <label>
          Password
          <input
            autoComplete="current-password"
            type="password"
            {...register("password")}
          />
        </label>
        {errors.password && <p role="alert">Enter your password</p>}
        {error && <p role="alert">{error}</p>}
        <button disabled={isSubmitting} className="primary w-full">
          Sign in <ArrowRight size={16} />
        </button>
      </form>
    </div>
  );
}
function Logo() {
  return (
    <div className="logo">
      <Boxes /> StockFlow
    </div>
  );
}
const groups: [string, typeof Boxes, string[]][] = [
  ["Overview", LayoutDashboard, ["dashboard"]],
  ["Catalog", Package, ["products", "categories"]],
  [
    "Inventory",
    Warehouse,
    [
      "inventory",
      "warehouses",
      "stock-in",
      "stock-out",
      "transfers",
      "stock-movements",
      "alerts",
    ],
  ],
  ["Transactions", Receipt, ["purchases", "sales", "invoices"]],
  ["Contacts", Users, ["suppliers", "customers"]],
  ["Analytics", ChartColumn, ["reports"]],
  ["Administration", Users, ["users", "activities", "profile", "settings"]],
];
export function allowed(k: string, user: User) {
  if (user.role === "STAFF")
    return [
      "products",
      "categories",
      "warehouses",
      "inventory",
      "purchases",
      "sales",
      "suppliers",
      "customers",
      "profile",
      "settings",
      "alerts",
    ].includes(k);
  return user.role === "ADMIN" || !["users", "activities"].includes(k);
}
export function Workspace({
  user,
  exit,
  theme,
  toggle,
  update,
}: {
  user: User;
  exit: () => void;
  theme: boolean;
  toggle: () => void;
  update: (u: User) => void;
}) {
  const kind = useLocation().pathname.slice(1);
  const [closed, hide] = useState(() => window.innerWidth < 800);
  const badge = useData<Page>("inventory", { status: "alerts", size: 1 });
  const group = groups.find((g) => g[2].includes(kind));
  const title = titles[kind] ?? label(kind);
  if (!group || !allowed(kind, user))
    return (
      <Navigate
        replace
        to={user.role === "STAFF" ? "/inventory" : "/dashboard"}
      />
    );
  return (
    <div className={closed ? "closed layout" : "layout"}>
      <aside>
        <Logo />
        {groups.map(([heading, Icon, keys]) => {
          const pages = keys.filter((k) => allowed(k, user));
          return pages.length ? (
            <nav key={heading}>
              <h4>{heading}</h4>
              {pages.map((k) => (
                <NavLink
                  key={k}
                  to={"/" + k}
                  onClick={() => {
                    if (window.innerWidth < 800) hide(true);
                  }}
                >
                  <Icon size={16} />
                  {titles[k] ?? label(k)}
                  {k === "alerts" && <b>{badge.data?.total ?? "…"}</b>}
                </NavLink>
              ))}
            </nav>
          ) : null;
        })}
      </aside>
      <main>
        <header>
          <button aria-label="Navigation" onClick={() => hide(!closed)}>
            <Menu size={18} />
          </button>
          <span>{group[0]}</span>
          <ChevronRight size={14} />
          {title}
          <button className="ml-auto" aria-label="Theme" onClick={toggle}>
            {theme ? <Sun size={18} /> : <Moon size={18} />}
          </button>
          <details>
            <summary>{user.name} ▾</summary>
            <div className="panel">
              <NavLink to="/profile">{user.role} · Profile</NavLink>
              <button onClick={exit}>
                <LogOut size={15} /> Sign out
              </button>
            </div>
          </details>
        </header>
        <article key={kind}>
          <h1>{title}</h1>
          {kind === "dashboard" ? (
            <Suspense fallback={<div className="loading">Loading dashboard…</div>}><Dashboard /></Suspense>
          ) : kind === "profile" ? (
            <section className="panel">
              <h3>
                {user.email} · {user.role}
              </h3>
              <Form
                kind="profile"
                initial={{ name: user.name }}
                done={async () => {
                  try {
                    update((await api.get<User>("auth/me")).data);
                  } catch {
                    exit();
                  }
                }}
              />
            </section>
          ) : kind === "settings" ? (
            <section className="panel">
              <h3>
                {user.zone} · {user.currency}
              </h3>
              <button onClick={toggle}>
                Switch to {theme ? "light" : "dark"} mode
              </button>
            </section>
          ) : ["stock-in", "stock-out"].includes(kind) ? (
            <section className="panel">
              <Form
                kind={kind}
                done={() => window.location.assign("/stock-movements")}
              />
            </section>
          ) : (
            <List kind={kind} user={user} />
          )}
        </article>
      </main>
    </div>
  );
}
export function App() {
  const [user, set] = useState<User | null>(),
    [theme, dark] = useState(localStorage.theme === "dark"),
    [toast, show] = useState("");
  function clear() {
    session();
    client.clear();
    set(null);
  }
  useEffect(() => {
    let timer: number;
    const alert = (e: Event) => {
      show((e as CustomEvent).detail);
      clearTimeout(timer);
      timer = window.setTimeout(() => show(""), 4000);
    };
    window.addEventListener("toast", alert);
    window.addEventListener("expired", clear);
    refresh().then(set).catch(clear);
    return () => {
      window.removeEventListener("toast", alert);
      window.removeEventListener("expired", clear);
      clearTimeout(timer);
    };
  }, []);
  return (
    <div className={theme ? "dark app" : "app"}>
      {user === undefined ? (
        <p className="loading">Checking session…</p>
      ) : !user ? (
        <Login done={set} />
      ) : (
        <Workspace
          user={user}
          update={set}
          exit={async () => {
            try {
              await api.post("auth/logout");
              clear();
            } catch (e) {
              show(message(e));
            }
          }}
          theme={theme}
          toggle={() => {
            localStorage.theme = theme ? "light" : "dark";
            dark(!theme);
          }}
        />
      )}
      {toast && (
        <div className="toast" role="status">
          {toast}
        </div>
      )}
    </div>
  );
}
