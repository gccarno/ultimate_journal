from app.core.habits import HabitSpec, completion_grid, current_streak, is_met, week_progress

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
