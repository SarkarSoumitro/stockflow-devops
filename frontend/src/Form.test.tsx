import { expect, it, vi } from "vitest";
import { api } from "./api";
import { mount } from "./testSupport";
import { screen, fireEvent } from "@testing-library/react";
import { Form } from "./Form";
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

it.each(["purchases", "sales"])("rejects duplicate items in %s", (kind) => {
  const request = vi.spyOn(api, "request").mockResolvedValue({});
  vi.spyOn(api, "get").mockResolvedValue({ data: { items: [] } });
  const line = { product_id: 1, price: 20, quantity: 2 };
  const view = mount(<Form kind={kind} done={vi.fn()} items={[line, line]} />);
  fireEvent.submit(view.container.querySelector("form")!);
  expect(
    screen.getByText("Add unique products and verify totals"),
  ).toBeTruthy();
  expect(request).not.toHaveBeenCalled();
});

it("keeps a rejected sale editable and sends corrected quantities", async () => {
  const done = vi.fn();
  const send = vi
    .spyOn(api, "request")
    .mockRejectedValueOnce(new Error("Conflict"))
    .mockResolvedValueOnce({});
  vi.spyOn(api, "get").mockResolvedValue({ data: { items: [] } });
  const view = mount(
    <Form
      kind="sales"
      done={done}
      initial={{ warehouse_id: "3" }}
      items={[{ product_id: 1, price: 20, quantity: 2 }]}
    />,
  );
  const form = view.container.querySelector("form")!;
  fireEvent.submit(form);
  expect(await screen.findByText("Conflict")).toBeTruthy();
  expect(done).not.toHaveBeenCalled();
  fireEvent.change(screen.getByLabelText("Units"), { target: { value: "1" } });
  fireEvent.change(screen.getByLabelText("Unit price"), {
    target: { value: "12.50" },
  });
  fireEvent.submit(form);
  await vi.waitFor(() => expect(done).toHaveBeenCalledOnce());
  expect(send).toHaveBeenLastCalledWith({
    method: "POST",
    url: "sales",
    data: expect.objectContaining({
      warehouse_id: 3,
      items: [{ product_id: 1, price: 12.5, quantity: 1 }],
    }),
  });
});
