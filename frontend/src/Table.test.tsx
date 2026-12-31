import { expect, it, vi } from "vitest";
import { api } from "./api";
import { mount, staff } from "./testSupport";
import { screen, fireEvent } from "@testing-library/react";
import { Grid, List } from "./Table";
it("shows zero as out of stock", () => {
  mount(
    <Grid rows={[{ product: "Mouse", quantity: 0, status: "OUT_OF_STOCK" }]} />,
  );
  expect(screen.getByText("OUT_OF_STOCK")).toBeTruthy();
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

it.each([
  ["sales", "Complete"],
  ["purchases", "Receive"],
])("confirms before posting %s", async (kind, action) => {
  Object.defineProperty(HTMLDialogElement.prototype, "showModal", {
    configurable: true,
    value: function (this: HTMLDialogElement) {
      this.open = true;
    },
  });
  const row = { id: 7, status: "CONFIRMED", total: 25 };
  vi.spyOn(api, "get").mockImplementation(async (path) => ({
    data: path === kind + "/7" ? row : { items: [row], total: 1 },
  }));
  const send = vi.spyOn(api, "post").mockResolvedValue({});
  vi.spyOn(window, "confirm")
    .mockReturnValueOnce(false)
    .mockReturnValueOnce(true);
  mount(<List kind={kind} user={{ ...staff, role: "MANAGER" }} />);
  fireEvent.click(await screen.findByText("View"));
  const button = await screen.findByText(action);
  fireEvent.click(button);
  expect(send).not.toHaveBeenCalled();
  fireEvent.click(button);
  await vi.waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
  expect(send).toHaveBeenCalledWith(kind + "/7/" + action.toLowerCase());
});

it("filters, sorts and pages monthly reports", async () => {
  const get = vi
    .spyOn(api, "get")
    .mockImplementation(async (path) => ({
      data: path.startsWith("reports/")
        ? { items: [{ month: "2026-01", total: 100 }], total: 21 }
        : { items: [], total: 0 },
    }));
  mount(<List kind="reports" user={{ ...staff, role: "ADMIN" }} />);
  fireEvent.change(screen.getByLabelText("Report"), {
    target: { value: "monthly" },
  });
  fireEvent.change(screen.getByLabelText("From"), {
    target: { value: "2026-01-01" },
  });
  fireEvent.click(await screen.findByText(/Month ↕/));
  await screen.findByText("2026-01");
  fireEvent.click(screen.getByLabelText("Next"));
  await vi.waitFor(() =>
    expect(get).toHaveBeenCalledWith(
      "reports/monthly",
      expect.objectContaining({
        params: expect.objectContaining({
          page: 1,
          sort: "month",
          direction: "asc",
          from: "2026-01-01",
        }),
      }),
    ),
  );
  fireEvent.click(screen.getByLabelText("Previous"));
  expect(await screen.findByText(/Page 1 of 2/)).toBeTruthy();
});
