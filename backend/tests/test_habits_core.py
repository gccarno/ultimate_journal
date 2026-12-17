from app.core.habits import HabitSpec, completion_grid, current_streak, has_goal, is_met, recent_total, week_progress

DAILY_BOOL = HabitSpec(kind="boolean", target=None, frequency="daily", per_week=None, start_date="2026-11-01")
READ = HabitSpec(kind="numeric", target=30, frequency="daily", per_week=None, start_date="2026-11-01")
GYM = HabitSpec(kind="boolean", target=None, frequency="weekly", per_week=3, start_date="2026-11-01")
TODAY = "2026-12-09"  # Wednesday; week starts Monday 2026-12-07


def days(*ds, v=1.0):
    return {d: v for d in ds}


def test_is_met_boolean_and_numeric():
    assert is_met(DAILY_BOOL, 1) and not is_met(DAILY_BOOL, 0) and not is_met(DAILY_BOOL, None)
    assert is_met(READ, 30) and is_met(READ, 45) and not is_met(READ, 29.5) and not is_met(READ, 0)


def test_streak_daily_counts_back():
    vals = days("2026-12-05", "2026-12-06", "2026-12-07", "2026-12-08", "2026-12-09")
    assert current_streak(DAILY_BOOL, vals, TODAY) == 5


def test_streak_today_unmet_does_not_break():
    vals = days("2026-12-05", "2026-12-06", "2026-12-07", "2026-12-08")
    assert current_streak(DAILY_BOOL, vals, TODAY) == 4


def test_streak_unchecked_day_breaks():
    vals = days("2026-12-05", "2026-12-06", "2026-12-08")
    vals["2026-12-07"] = 0
    assert current_streak(DAILY_BOOL, vals, TODAY) == 1


def test_streak_numeric_below_target_breaks():
    vals = {"2026-12-07": 30, "2026-12-08": 20, "2026-12-09": 31}
    assert current_streak(READ, vals, TODAY) == 1


def test_streak_stops_at_start_date():
    spec = HabitSpec(kind="boolean", target=None, frequency="daily", per_week=None, start_date="2026-12-07")
    vals = days("2026-12-05", "2026-12-06", "2026-12-07", "2026-12-08", "2026-12-09")
    assert current_streak(spec, vals, TODAY) == 3


def test_streak_weekly_counts_weeks():
    vals = days("2026-11-23", "2026-11-25", "2026-11-27",      # week of 11-23: 3
                "2026-11-30", "2026-12-01", "2026-12-04",      # week of 11-30: 3
                "2026-12-07", "2026-12-08", "2026-12-09")      # this week: 3 (complete)
    assert current_streak(GYM, vals, TODAY) == 3


def test_streak_weekly_current_week_incomplete_does_not_break():
    vals = days("2026-11-23", "2026-11-25", "2026-11-27",
                "2026-11-30", "2026-12-01", "2026-12-04",
                "2026-12-08")
    assert current_streak(GYM, vals, TODAY) == 2


def test_streak_weekly_short_week_breaks():
    vals = days("2026-11-23", "2026-11-25", "2026-11-27",
                "2026-11-30", "2026-12-01")
    assert current_streak(GYM, vals, TODAY) == 0


def test_week_progress():
    vals = days("2026-12-06", "2026-12-07", "2026-12-09")   # 12-06 is last week
    assert week_progress(GYM, vals, TODAY) == (2, 3)
    assert week_progress(DAILY_BOOL, vals, TODAY) == (2, 7)


def test_grid_marks_before_start():
    spec = HabitSpec(kind="numeric", target=30, frequency="daily", per_week=None, start_date="2026-12-08")
    grid = completion_grid(spec, {"2026-12-08": 10, "2026-12-09": 30}, "2026-12-07", "2026-12-09")
    assert grid == [
        {"date": "2026-12-07", "value": None, "met": False, "before_start": True},
        {"date": "2026-12-08", "value": 10, "met": False, "before_start": False},
        {"date": "2026-12-09", "value": 30, "met": True, "before_start": False},
    ]


# --- bad habits (a tick or value is a slip; a numeric target is a limit) and tracking-only habits ---

def bad(kind="boolean", target=None, freq="daily", per_week=None, start="2026-12-01"):
    return HabitSpec(kind, target, freq, per_week, start, polarity="bad")


def test_bad_boolean_counts_clean_days_until_yesterday():
    assert current_streak(bad(), {"2026-12-05": 1.0}, "2026-12-10") == 4


def test_bad_slip_today_resets():
    assert current_streak(bad(), {"2026-12-10": 1.0}, "2026-12-10") == 0


def test_bad_zero_value_is_clean():
    assert current_streak(bad(), {"2026-12-09": 0.0, "2026-12-05": 1.0}, "2026-12-10") == 4


def test_bad_streak_stops_at_start():
    assert current_streak(bad(start="2026-12-07"), {}, "2026-12-10") == 3


def test_bad_numeric_limit_inclusive():
    s = bad("numeric", 60.0)
    assert is_met(s, None) and is_met(s, 60.0) and not is_met(s, 60.5)
    assert current_streak(s, {"2026-12-09": 60.0, "2026-12-08": 61.0}, "2026-12-10") == 1


def test_bad_weekly_skips_current_week_until_over():
    s = bad(freq="weekly", per_week=1, start="2026-11-23")
    v = {"2026-12-08": 1.0, "2026-12-01": 1.0, "2026-12-02": 1.0}
    assert current_streak(s, v, "2026-12-16") == 1


def test_bad_weekly_current_week_over_allowance_is_zero():
    s = bad(freq="weekly", per_week=1, start="2026-11-23")
    assert current_streak(s, {"2026-12-14": 1.0, "2026-12-15": 1.0}, "2026-12-16") == 0


def test_bad_weekly_zero_allowed():
    s = bad(freq="weekly", per_week=0, start="2026-11-23")
    assert current_streak(s, {"2026-12-01": 1.0}, "2026-12-16") == 1  # week of 12-07 clean, 11-30 has a slip


def test_bad_week_progress_counts_slips():
    assert week_progress(bad(freq="weekly", per_week=1), {"2026-12-14": 1.0}, "2026-12-16") == (1, 1)
    assert week_progress(bad(), {"2026-12-15": 1.0}, "2026-12-16") == (1, 0)


def test_tracking_only_has_no_goal():
    s = HabitSpec("numeric", None, "daily", None, "2026-12-01")
    assert not has_goal(s) and not is_met(s, 99.0)
    assert current_streak(s, {"2026-12-09": 3.0}, "2026-12-10") is None
    assert week_progress(s, {}, "2026-12-10") == (0, 0)


def test_goal_habits_have_goal():
    assert has_goal(DAILY_BOOL) and has_goal(READ) and has_goal(bad()) and has_goal(bad("numeric", 0.0))


def test_recent_total_last_7_days():
    assert recent_total({"2026-12-03": 5.0, "2026-12-04": 2.0, "2026-12-10": 1.5}, "2026-12-10") == 3.5
