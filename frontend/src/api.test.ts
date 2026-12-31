import { afterEach, expect, it, vi } from "vitest";
import { all, api, refresh, session } from "./api";

afterEach(() => {
  session();
  vi.restoreAllMocks();
});

it("shares a refresh in flight and releases it after failure", async () => {
  const request = vi
    .spyOn(api, "post")
    .mockRejectedValueOnce(new Error("expired"))
    .mockResolvedValueOnce({
      data: {
        accessToken: "new",
        user: { id: 7, currency: "BDT", zone: "Asia/Dhaka" },
      },
    });
  const first = refresh();
  expect(refresh()).toBe(first);
  await expect(first).rejects.toThrow("expired");
  expect(request).toHaveBeenCalledOnce();
  expect(await refresh()).toMatchObject({ id: 7 });
  expect(request).toHaveBeenCalledTimes(2);
});

it("preserves report filters while loading all export pages", async () => {
  const get = vi
    .spyOn(api, "get")
    .mockResolvedValueOnce({ data: { items: [{ units: 2 }], total: 2 } })
    .mockResolvedValueOnce({ data: { items: [{ units: 4 }], total: 2 } });
  expect(await all("reports/daily", { warehouse_id: 1 })).toEqual([
    { units: 2 },
    { units: 4 },
  ]);
  expect(get).toHaveBeenCalledTimes(2);
  expect(get).toHaveBeenLastCalledWith("reports/daily", {
    params: { warehouse_id: 1, page: 1, size: 200 },
  });
});
