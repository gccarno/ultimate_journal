import { expect, test } from "@playwright/test";

test("a quote you add greets you today and can be removed", async ({ page }) => {
  await page.goto("/?slot=morning");
  await expect(page.getByRole("figure", { name: "Quote" })).toBeVisible();
  await page.goto("/prompts");
  await page.getByRole("link", { name: "See the quotes" }).click();
  await page.getByLabel("Quote", { exact: true }).fill("E2E: begin again.");
  await page.getByLabel("Who said it (optional)").fill("Nobody");
  await page.getByRole("button", { name: "Add quote" }).click();
  await expect(page.getByText("E2E: begin again.")).toBeVisible();
  for (const slot of ["morning", "evening"]) {
    await page.goto(`/?slot=${slot}`);
    await expect(page.getByRole("figure", { name: "Quote" })).toContainText("E2E: begin again.");
  }
  await page.goto("/quotes");
  await page.getByRole("button", { name: "Delete E2E: begin again." }).click();
  await expect(page.getByText("None yet.")).toBeVisible();
});
