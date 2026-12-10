import { expect, test } from "@playwright/test";

test("a full day: habit, morning, evening, thought record, export", async ({ page, request }) => {
  // Habit
  await page.goto("/habits");
  await page.getByLabel("Name").fill("Read");
  await page.getByLabel("An amount").check();
  await page.getByLabel("Target").fill("30");
  await page.getByLabel("Unit").fill("pages");
  await page.getByRole("button", { name: "Add habit" }).click();
  await expect(page.getByRole("heading", { name: "Read" })).toBeVisible();

  // Morning
  await page.goto("/?slot=morning");
  await page.getByRole("radio", { name: "6" }).click();
  await page.getByLabel("Intention").fill("Finish the report");
  await page.getByLabel("Your answer").fill("The deadline");
  await expect(page.getByText("Saved")).toBeVisible();

  // Evening
  await page.getByRole("tab", { name: "Evening" }).click();
  await page.getByRole("radio", { name: "7" }).click();
  await page.getByLabel("Read").fill("20");
  await page.getByLabel("Read").press("Enter");
  await page.getByLabel("What went well").fill("Walked at lunch");
  await expect(page.getByText("Saved")).toBeVisible();
  await page.getByRole("link", { name: "Open a thought record" }).click();

  // Thought record
  await page.getByLabel("Automatic thought").fill("I'm behind on everything");
  await page.getByRole("button", { name: "Catastrophizing" }).click();
  await page.getByLabel("Emotion", { exact: true }).fill("anxious");
  await page.getByRole("button", { name: "Add emotion" }).click();
  await page.getByLabel("anxious, before").fill("80");
  await page.getByLabel("anxious, after").fill("40");
  await page.getByRole("button", { name: "Save thought record" }).click();
  await expect(page).toHaveURL(/\/thought\/[0-9a-f-]{36}$/);

  // Export
  await page.goto("/export");
  const href = await page.getByRole("link", { name: "Download Markdown" }).getAttribute("href");
  const md = await (await request.get(href!)).text();
  expect(md).toContain("Finish the report");
  expect(md).toContain("Read 20/30 pages ✗");
  expect(md).toContain("Catastrophizing");
  expect(md).toContain("anxious 80 → 40");
});
