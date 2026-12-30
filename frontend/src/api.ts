import axios from "axios";
import { QueryClient, useQuery } from "@tanstack/react-query";
export type Row = Record<string, string | number | boolean | null>;
export type Page = { items: Row[]; total: number };
export type User = {
  id: number;
  name: string;
  email: string;
  role: "ADMIN" | "MANAGER" | "STAFF";
  currency: string;
  zone: string;
};
type Session = { accessToken: string; user: User };
export const client = new QueryClient({
  defaultOptions: { queries: { retry: false, staleTime: 15000 } },
});
export const api = axios.create({
  baseURL: "/api/v1/",
  headers: { "X-StockFlow": "1" },
});
let token = "",
  pending: Promise<User> | undefined;
export let currency = "BDT",
  zone = "Asia/Dhaka";
export function session(data?: Session) {
  token = data?.accessToken ?? "";
  if (data) {
    currency = data.user.currency;
    zone = data.user.zone;
  }
}
export function refresh() {
  return (pending ??= api
    .post<Session>("auth/refresh")
    .then(({ data }) => {
      session(data);
      return data.user;
    })
    .finally(() => {
      pending = undefined;
    }));
}
api.interceptors.request.use((c) => {
  if (
    token &&
    !["auth/login", "auth/refresh", "auth/logout"].includes(c.url ?? "")
  )
    c.headers.Authorization = "Bearer " + token;
  return c;
});
api.interceptors.response.use(
  (r) => r,
  async (e) => {
    const c = e.config;
    if (
      e.response?.status === 401 &&
      c &&
      !c.retried &&
      c.headers.Authorization
    ) {
      c.retried = true;
      try {
        await refresh();
      } catch {
        window.dispatchEvent(new Event("expired"));
        throw e;
      }
      return api(c);
    }
    throw e;
  },
);
export function message(e: unknown) {
  return axios.isAxiosError(e)
    ? (e.response?.data?.message ??
        (e.response?.status === 403
          ? "Access denied"
          : e.response?.status === 401
            ? "Sign in again or check your password"
            : e.message))
    : e instanceof Error
      ? e.message
      : "Request failed";
}
export function notify(s: string) {
  window.dispatchEvent(new CustomEvent("toast", { detail: s }));
}
export function useData<T>(path: string, params: Row = {}, enabled = true) {
  return useQuery({
    queryKey: [path, params],
    queryFn: async () => (await api.get<T>(path, { params })).data,
    enabled,
  });
}
export async function all(path: string, params: Row = {}) {
  const rows: Row[] = [];
  for (let page = 0; ; page++) {
    const { data } = await api.get<Page>(path, {
      params: { ...params, size: 200, page },
    });
    rows.push(...data.items);
    if (!data.items.length || rows.length >= data.total) return rows;
  }
}
export const label = (s: string) =>
  s.replaceAll(/[-_]/g, " ").replace(/\b\w/g, (x) => x.toUpperCase());
export const money = (n: unknown) =>
  new Intl.NumberFormat("en-BD", { style: "currency", currency }).format(
    Number(n),
  );
export const today = () =>
  new Date().toLocaleDateString("sv-SE", { timeZone: zone });
export function format(k: string, v: Row[string]) {
  if (v == null) return "—";
  if (typeof v === "boolean") return v ? "Active" : "Inactive";
  if (k.endsWith("_at"))
    return new Date(String(v)).toLocaleString("en-GB", { timeZone: zone });
  if (/price|total|discount|tax|valuation|value|monthly_|today_/.test(k))
    return money(v);
  return String(v);
}
