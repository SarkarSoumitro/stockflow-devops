import { afterEach, expect, it, vi } from "vitest";
import { render, screen, fireEvent, cleanup } from "@testing-library/react";
import { QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router-dom";
import { Login, Workspace } from "./App";
import { client, api, type User } from "./api";
import { Form } from "./Form";
import { Grid, List } from "./Table";
import { Dashboard } from "./Dashboard";
import type { ReactNode } from "react";
const staff: User = {
  id: 1,
  name: "Worker",
  role: "STAFF",
  zone: "Asia/Dhaka",
  currency: "BDT",
  email: "user@example.test",
};
function mount(node: ReactNode) {
  return render(
    <QueryClientProvider client={client}>{node}</QueryClientProvider>,
  );
}
afterEach(() => {
  cleanup();
  client.clear();
  vi.restoreAllMocks();
});
it("rejects malformed sign-in before sending", async () => {
  const spy = vi.spyOn(api, "post");
  render(<Login done={vi.fn()} />);
  fireEvent.click(screen.getByRole("button"));
  expect(await screen.findByText("Enter a valid email")).toBeTruthy();
  expect(spy).not.toHaveBeenCalled();
});
it.each(["products", "purchases", "sales", "stock-in", "stock-out"])(
  "requires fields for %s",
  (kind) => {
    vi.spyOn(api, "get").mockResolvedValue({ data: { items: [], total: 0 } });
    const view = mount(<Form kind={kind} done={vi.fn()} />);
    expect(view.container.querySelector("form")?.checkValidity()).toBe(false);
    if (["sales", "purchases"].includes(kind)) {
      fireEvent.click(screen.getByText("+ Add item"));
      expect(screen.getAllByLabelText("Units")).toHaveLength(2);
      fireEvent.click(screen.getAllByLabelText("Remove item")[0]);
      expect(screen.getAllByLabelText("Units")).toHaveLength(1);
    }
  },
);
it("shows zero as out of stock", () => {
  mount(
    <Grid rows={[{ product: "Mouse", quantity: 0, status: "OUT_OF_STOCK" }]} />,
  );
  expect(screen.getByText("OUT_OF_STOCK")).toBeTruthy();
});
it("redirects staff from users and hides restricted actions", async () => {
  vi.spyOn(api, "get").mockResolvedValue({ data: { items: [], total: 0 } });
  mount(
    <MemoryRouter initialEntries={["/users"]}>
      <Workspace
        user={staff}
        theme={false}
        toggle={vi.fn()}
        exit={vi.fn()}
        update={vi.fn()}
      />
    </MemoryRouter>,
  );
  expect(
    await screen.findByRole("heading", { name: "Inventory", level: 1 }),
  ).toBeTruthy();
  expect(screen.queryByText("User management")).toBeNull();
});
it("loads real response values in dashboard", async () => {
  vi.spyOn(api, "get").mockResolvedValue({
    data: {
      products: 27,
      top: [],
      trend: [],
      mix: [],
      locations: [],
      movement: [],
    },
  });
  mount(<Dashboard />);
  expect(screen.getByText(/Loading dashboard/)).toBeTruthy();
  expect(await screen.findByText("27")).toBeTruthy();
});
it("shows network errors", async () => {
  vi.spyOn(api, "get").mockRejectedValue(new Error("Unavailable"));
  mount(<Dashboard />);
  expect(await screen.findByRole("alert")).toBeTruthy();
});
it("combines debounced search and stock filters", async () => {
  const get = vi
    .spyOn(api, "get")
    .mockResolvedValue({ data: { total: 0, items: [] } });
  mount(<List kind="inventory" user={staff} />);
  fireEvent.change(screen.getByLabelText("Search"), {
    target: { value: "mouse" },
  });
  fireEvent.change(screen.getByLabelText("status"), {
    target: { value: "LOW_STOCK" },
  });
  await vi.waitFor(() =>
    expect(get).toHaveBeenCalledWith(
      "inventory",
      expect.objectContaining({
        params: expect.objectContaining({ q: "mouse", status: "LOW_STOCK" }),
      }),
    ),
  );
});
