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

test("predict, come back to rate, and leave To finish", async ({ page }) => {
  await page.goto("/worksheets/new/predict_and_compare");
  await page.getByLabel("Your answer").first().fill("Nothing will be fun");
  await page.getByLabel("Activity").fill("Walk by the river");
  await page.getByLabel("Who with").fill("Sam");
  await page.getByLabel("Expected satisfaction, row 1").fill("20");
  await page.getByRole("button", { name: "Add an activity" }).click();
  await page.getByLabel("Activity").nth(1).fill("Cook soup");
  await page.getByRole("button", { name: "Save worksheet" }).click();
  await expect(page).toHaveURL(/\/worksheets\/[0-9a-f-]{36}$/);

  await page.goto("/worksheets");
  const open = page.getByRole("region", { name: "To finish" });
  await expect(open).toContainText("2 left to rate");
  if (process.env.SHOTS) await page.screenshot({ path: `${process.env.SHOTS}/finish.png` });
  await open.getByRole("link", { name: "Nothing will be fun" }).click();
  await page.getByLabel("Actual satisfaction, row 1").fill("60");
  await page.getByLabel("Actual satisfaction, row 2").click(); // left at 50 on purpose
  await expect(page.getByText("Saved", { exact: true })).toBeVisible();
  if (process.env.SHOTS) {
    await page.screenshot({ path: `${process.env.SHOTS}/predict.png`, fullPage: true });
    await page.setViewportSize({ width: 390, height: 800 });
    await page.screenshot({ path: `${process.env.SHOTS}/predict-narrow.png`, fullPage: true });
  }
  await page.goto("/worksheets");
  await expect(page.getByRole("region", { name: "Last 90 days" })).toContainText("Nothing will be fun");
  await expect(open).toHaveCount(0);
});

const TITLES = {
  one_small_step: "One small step", follow_the_thought: "Follow the thought down",
  fear_ladder: "Fear ladder", replay_a_conversation: "Replay a conversation",
};
for (const [id, title] of Object.entries(TITLES)) {
  test(`${title} saves and reopens every answer`, async ({ page }) => {
    await page.goto("/worksheets");
    await page.getByRole("link", { name: title, exact: true }).click();
    await expect(page).toHaveURL(new RegExp(`/new/${id}$`));
    await expect(page.getByRole("heading", { level: 1, name: title })).toBeVisible();
    const boxes = page.getByRole("textbox");
    const n = await boxes.count();
    expect(n).toBeGreaterThan(3);
    for (let i = 0; i < n; i++) await boxes.nth(i).fill(`${title} ${i}`);
    const sliders = page.getByRole("slider"); // a list's later rating appears once its row is named
    const s = await sliders.count();
    for (let i = 0; i < s; i++) await sliders.nth(i).fill(String(10 + 10 * i));
    await page.getByRole("button", { name: "Save worksheet" }).click();
    await expect(page).toHaveURL(/\/worksheets\/[0-9a-f-]{36}$/);
    await page.reload();
    for (let i = 0; i < n; i++) await expect(boxes.nth(i)).toHaveValue(`${title} ${i}`);
    for (let i = 0; i < s; i++) await expect(sliders.nth(i)).toHaveValue(String(10 + 10 * i));
    if (process.env.SHOTS) await page.screenshot({ path: `${process.env.SHOTS}/${id}.png`, fullPage: true });
  });
}

test("a prompt opens its worksheet, tied to that check-in", async ({ page, request, baseURL }) => {
  const D = "2026-11-02";
  await request.put(`/api/entries/${D}/morning`, {
    headers: { Origin: baseURL! },
    data: { mood: 5, prompt_id: "m-reframing-04", prompt_text: "What rule are you holding yourself to today?", fields: { answer: "Be perfect" } },
  });
  await page.goto(`/?date=${D}&slot=morning`);
  const link = page.getByRole("link", { name: "Open Weigh it up" });
  await expect(link).toBeVisible();
  if (process.env.SHOTS) { await page.waitForTimeout(800); await page.screenshot({ path: `${process.env.SHOTS}/link.png` }); }
  await link.click();
  await page.getByLabel("Your answer").first().fill("I must be perfect");
  await page.getByRole("button", { name: "Save worksheet" }).click();
  await expect(page).toHaveURL(/\/worksheets\/[0-9a-f-]{36}$/);
  await page.reload();
  await expect(page.getByText("Monday, November 2")).toBeVisible();
  await page.getByRole("link", { name: "morning check-in" }).click();
  await expect(page.getByLabel("Your answer")).toHaveValue("Be perfect");
});
