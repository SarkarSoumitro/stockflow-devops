const { test, expect } = require("@playwright/test");

test("sign in through Nginx, restore the session and revoke it", async ({ page }) => {
  await page.goto("http://127.0.0.1/");
  const signIn = page.getByRole("button", { name: "Sign in" });
  await page.locator('input[type=email]').fill("browser@example.test");
  await page.locator('input[type=password]').fill("Local-test-only-829!");
  await signIn.click();
  await expect(page).toHaveURL(/dashboard/);
  const category = "E2E-" + Date.now();
  await page.getByRole("link", { name: "Categories" }).click();
  await page.getByRole("button", { name: "Add new" }).click();
  const dialog = page.getByRole("dialog");
  await expect(dialog).toBeVisible();
  await dialog.getByRole("textbox", { name: /name/i }).fill(category);
  await dialog.getByRole("button", { name: "Save changes" }).click();
  await expect(dialog).toBeHidden();
  await page.getByLabel("Search").fill(category);
  await expect(page.getByRole("cell", { name: category })).toBeVisible();
  await page.reload();
  await expect(page.locator("summary")).toBeVisible();
  await page.getByLabel("Search").fill(category);
  await expect(page.getByRole("cell", { name: category })).toBeVisible();
  await page.locator("summary").click();
  await page.getByRole("button", { name: "Sign out" }).click();
  await expect(signIn).toBeVisible();
  await page.reload();
  await expect(signIn).toBeVisible();
});
