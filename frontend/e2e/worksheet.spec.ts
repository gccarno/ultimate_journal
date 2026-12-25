import { expect, test } from "@playwright/test";

test("fill in a worksheet, reload it, and find it in the export", async ({ page, request }) => {
  await page.goto("/worksheets");
  await page.getByRole("link", { name: "Weigh it up" }).click();
  const answers = page.getByLabel("Your answer");
  await answers.nth(0).fill("I have to be perfect");
  await answers.nth(1).fill("I do careful work");
  await page.getByRole("button", { name: "Save worksheet" }).click();
  await expect(page).toHaveURL(/\/worksheets\/[0-9a-f-]{36}$/);

  await answers.nth(2).fill("I put things off");
  await page.getByRole("slider").fill("35");
  await answers.nth(3).fill("Good work can have flaws");
  await answers.nth(3).blur();
  await expect(page.getByText("Saved", { exact: true })).toBeVisible();

  await page.reload();
  await expect(answers.nth(0)).toHaveValue("I have to be perfect");
  await expect(answers.nth(3)).toHaveValue("Good work can have flaws");
  await expect(page.getByRole("slider")).toHaveValue("35");
  if (process.env.SHOTS) {
    await page.screenshot({ path: `${process.env.SHOTS}/sheet.png`, fullPage: true });
    await page.goto("/worksheets");
    await expect(page.getByRole("link", { name: "I have to be perfect" })).toBeVisible();
    await page.screenshot({ path: `${process.env.SHOTS}/list.png` });
    await page.setViewportSize({ width: 390, height: 800 });
    await page.screenshot({ path: `${process.env.SHOTS}/list-narrow.png` });
  }

  await page.goto("/export");
  const href = await page.getByRole("link", { name: "Download Markdown" }).getAttribute("href");
  const md = await (await request.get(href!)).text();
  expect(md).toContain("### Weigh it up");
  expect(md).toContain("> I put things off");
  expect(md).toContain("Helps 35, Costs 65");
});
