import { expect, it, vi } from "vitest";
import { api } from "./api";
import { mount, staff } from "./testSupport";
import { render, screen, fireEvent } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { App, Login, Workspace } from "./App";
it("rejects malformed sign-in before sending", async () => {
  const spy = vi.spyOn(api, "post");
  render(<Login done={vi.fn()} />);
  fireEvent.click(screen.getByRole("button"));
  expect(await screen.findByText("Enter a valid email")).toBeTruthy();
  expect(spy).not.toHaveBeenCalled();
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

it("restores a session, toggles theme and logs out", async () => {
  const post = vi
    .spyOn(api, "post")
    .mockResolvedValueOnce({ data: { accessToken: "test", user: staff } })
    .mockResolvedValueOnce({});
  vi.spyOn(api, "get").mockResolvedValue({ data: { items: [], total: 0 } });
  const view = mount(
    <MemoryRouter initialEntries={["/inventory"]}>
      <App />
    </MemoryRouter>,
  );
  fireEvent.click(await screen.findByLabelText("Theme"));
  expect(view.container.querySelector(".dark")).toBeTruthy();
  fireEvent.click(screen.getByLabelText("Navigation"));
  fireEvent.click(screen.getByText("Sign out"));
  expect(await screen.findByRole("button", { name: "Sign in" })).toBeTruthy();
  expect(post).toHaveBeenLastCalledWith("auth/logout");
});

it("allows retry after a rejected login", async () => {
  const done = vi.fn();
  vi.spyOn(api, "post")
    .mockRejectedValueOnce(new Error("Invalid credentials"))
    .mockResolvedValueOnce({ data: { user: staff } });
  const { container } = render(<Login done={done} />);
  fireEvent.change(container.querySelector("input[type=email]")!, {
    target: { value: staff.email },
  });
  fireEvent.change(container.querySelector("input[type=password]")!, {
    target: { value: "test" },
  });
  fireEvent.click(screen.getByRole("button"));
  expect(await screen.findByText("Invalid credentials")).toBeTruthy();
  expect(done).not.toHaveBeenCalled();
  fireEvent.click(screen.getByRole("button"));
  await vi.waitFor(() => expect(done).toHaveBeenCalledWith(staff));
});
