import { afterEach, vi } from "vitest";
import { render, cleanup } from "@testing-library/react";
import { QueryClientProvider } from "@tanstack/react-query";
import { client, type User } from "./api";
import type { ReactNode } from "react";
export const staff: User = {
  id: 1,
  name: "Worker",
  role: "STAFF",
  zone: "Asia/Dhaka",
  currency: "BDT",
  email: "user@example.test",
};
export function mount(node: ReactNode) {
  return render(
    <QueryClientProvider client={client}>{node}</QueryClientProvider>,
  );
}
afterEach(() => {
  cleanup();
  client.clear();
  vi.restoreAllMocks();
});
