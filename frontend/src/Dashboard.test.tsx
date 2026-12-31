import { expect, it, vi } from "vitest";
import { api } from "./api";
import { mount } from "./testSupport";
import { screen } from "@testing-library/react";
import { Dashboard } from "./Dashboard";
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
