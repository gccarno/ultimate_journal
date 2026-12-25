import { expect, test } from "@playwright/test";

const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
const add = (s: string, n: number) => { const [y, m, d] = s.split("-").map(Number); return iso(new Date(y, m - 1, d + n)); };

test("review a week: habits, summary, and an answer that survives a new summary", async ({ page, request, baseURL }) => {
  const now = new Date();
  const week = add(iso(now), -((now.getDay() + 6) % 7) - 7); // last week's Monday
  const headers = { Origin: baseURL! };
  const start_date = add(week, -49);
  await request.put(`/api/entries/${week}/morning`, { headers, data: { mood: 4, prompt_id: "x", prompt_text: "Q?", fields: { intention: "Finish the slides" } } });
  const habits = [
    { data: { name: "Run", kind: "boolean", frequency: "weekly", per_week: 3 }, days: [1, 1, 0, 1, 2, 2, 2, 3] },
    { data: { name: "Late snacks", kind: "boolean", frequency: "weekly", per_week: 2, polarity: "bad" }, days: [4, 3, 3, 2, 2, 1, 2, 2] },
    { data: { name: "Stretching", kind: "boolean", frequency: "daily", color: "blue" }, days: [6, 6, 5, 6, 5, 5, 4, 2] },
  ];
  for (const h of habits) {
    const { id } = await (await request.post("/api/habits", { headers, data: { ...h.data, start_date } })).json();
    for (const [w, n] of h.days.entries())
      for (let i = 0; i < n; i++) await request.put(`/api/checkins/${id}/${add(start_date, 7 * w + i)}`, { headers, data: { value: 1 } });
  }

  await page.goto(`/review/${week}`);
  const report = page.getByRole("region", { name: "Habits over eight weeks" });
  await expect(report.getByRole("listitem").filter({ hasText: "Run" })).toContainText("Getting better");
  await expect(report.getByRole("listitem").filter({ hasText: "Late snacks" })).toContainText("Steady");
  await expect(report.getByRole("listitem").filter({ hasText: "Stretching" })).toContainText("Slipping");
  await page.getByRole("checkbox", { name: /What went well this week/ }).check();
  await page.getByLabel("Your answer").fill("The talk landed");

  await page.getByRole("button", { name: "Summarize my week with Claude" }).click();
  await expect(page.getByText("You started the week low")).toBeVisible();
  await expect(page.getByRole("checkbox", { name: /What else helped you feel lighter/ })).toBeVisible();
  await expect(page.getByLabel("Your answer")).toHaveValue("The talk landed");

  await page.reload();
  await expect(page.getByText("You started the week low")).toBeVisible();
  await expect(page.getByLabel("Your answer")).toHaveValue("The talk landed");
  await expect(page.getByRole("checkbox", { name: /What was the hardest moment/ })).toHaveCount(0);
  if (process.env.SHOTS) {
    for (const light of ["dawn", "dusk"]) {
      await page.evaluate((l) => { document.documentElement.dataset.light = l; }, light);
      await page.waitForTimeout(800);
      await page.screenshot({ path: `${process.env.SHOTS}/review-${light}.png`, fullPage: true });
    }
    await page.setViewportSize({ width: 390, height: 800 });
    await page.screenshot({ path: `${process.env.SHOTS}/review-narrow.png`, fullPage: true });
  }
});
