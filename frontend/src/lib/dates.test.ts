import { afterEach, describe, expect, it, vi } from "vitest";
import { addDays, mondayOf, todayLocal, weekdayName, weekToReview } from "./dates";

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

describe("weeks", () => {
  it("start on Monday, including on a Sunday and across a year", () => {
    expect(mondayOf("2026-12-14")).toBe("2026-12-14");
    expect(mondayOf("2026-12-20")).toBe("2026-12-14");
    expect(mondayOf("2027-01-01")).toBe("2026-12-28");
  });

  it("weekToReview is this week on a Sunday, otherwise last week", () => {
    expect(weekToReview("2026-12-20")).toBe("2026-12-14");
    expect(weekToReview("2026-12-21")).toBe("2026-12-14");
    expect(weekToReview("2026-12-19")).toBe("2026-12-07");
  });
});
