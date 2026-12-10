import { afterEach, describe, expect, it, vi } from "vitest";
import { addDays, todayLocal, weekdayName } from "./dates";

describe("dates", () => {
  afterEach(() => vi.useRealTimers());

  it("todayLocal uses the local calendar date, not UTC", () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date(2026, 11, 9, 23, 30)); // 23:30 local on Dec 9
    expect(todayLocal()).toBe("2026-12-09");
  });

  it("addDays crosses month and year boundaries", () => {
    expect(addDays("2026-12-31", 1)).toBe("2027-01-01");
    expect(addDays("2026-03-01", -1)).toBe("2026-02-28");
  });

  it("weekdayName", () => {
    expect(weekdayName("2026-12-09")).toBe("Wednesday");
  });
});
