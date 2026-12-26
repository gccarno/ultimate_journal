from datetime import date, timedelta

from app.core.habits import HabitSpec
from app.core.review import habit_report, is_finished, report_text, week_end

W = "2026-12-14"  # a Monday
SUN = "2026-12-20"


def days(monday, *offsets, value=1.0):
    return {(date.fromisoformat(monday) + timedelta(days=i)).isoformat(): value for i in offsets}


def back(n):
    return (date.fromisoformat(W) - timedelta(days=7 * n)).isoformat()


def spec(**over):
    return HabitSpec(**{"kind": "boolean", "target": None, "frequency": "daily", "per_week": None,
                        "start_date": "2026-01-01", "polarity": "good", **over})


def weekly(counts, **over):
    """A report where the week n weeks ago has counts[n] ticked days."""
    values = {}
    for n, c in enumerate(counts):
        values |= days(back(n), *range(c))
    return habit_report(spec(**over), values, W, SUN)


def test_week_bounds():
    assert week_end(W) == SUN
    assert not is_finished(W, "2026-12-19")
    assert is_finished(W, SUN) and is_finished(W, "2027-01-05")


def test_goal_weeks_oldest_first_and_blank_before_start():
    r = habit_report(spec(start_date=back(2)), days(W, 0, 1, 2) | days(back(1), 0), W, SUN)
    assert r["measure"] == "goal"
    assert len(r["weeks"]) == 8 and r["weeks"][:5] == [None] * 5
    assert r["weeks"][5:] == [{"week": back(2), "value": 0, "of": 7}, {"week": back(1), "value": 1, "of": 7},
                              {"week": W, "value": 3, "of": 7}]


def test_goal_trend():
    assert weekly([5, 3, 3, 3, 3])["trend"] == "better"
    assert weekly([1, 3, 3, 3, 3])["trend"] == "worse"
    assert weekly([3, 3, 3, 3, 3])["trend"] == "steady"


def test_trend_threshold_is_ten_points_inclusive():
    # Weekly goal of 5: 3 of 5 (60%) against an average of 50% (2, 3, 2, 3 of 5) is exactly 10 points.
    assert weekly([3, 2, 3, 2, 3], frequency="weekly", per_week=5)["trend"] == "better"
    assert weekly([2, 2, 3, 2, 2], frequency="weekly", per_week=5)["trend"] == "steady"  # 5 points under


def test_trend_uses_only_the_last_four_earlier_weeks():
    assert weekly([3, 3, 3, 3, 3, 7, 7, 7])["trend"] == "steady"


def test_bad_weekly_counts_slip_days():
    r = weekly([1, 3, 3], frequency="weekly", per_week=2, polarity="bad", start_date=back(2))
    assert r["measure"] == "slips" and r["weeks"][-1] == {"week": W, "value": 1, "of": 2}
    assert r["trend"] == "better"
    assert weekly([4, 2, 2], frequency="weekly", per_week=2, polarity="bad", start_date=back(2))["trend"] == "worse"
    assert weekly([2, 2, 1], frequency="weekly", per_week=2, polarity="bad", start_date=back(2))["trend"] == "steady"


def test_bad_daily_uses_clean_days():
    r = weekly([1, 3, 3], polarity="bad", start_date=back(2))
    assert r["measure"] == "goal" and r["weeks"][-1]["value"] == 6 and r["trend"] == "better"


def test_total_has_no_judgement():
    def total(*amounts):
        values = {back(n): float(a) for n, a in enumerate(amounts)}
        return habit_report(spec(kind="numeric", start_date=back(len(amounts) - 1)), values, W, SUN)
    assert total(30, 20, 20)["measure"] == "total"
    assert total(30, 20, 20)["weeks"][-1] == {"week": W, "value": 30.0, "of": None}
    assert total(30, 20, 20)["trend"] == "up"
    assert total(10, 20, 20)["trend"] == "down"
    assert total(21, 20, 20)["trend"] == "steady"
    assert total(5, 0, 0)["trend"] == "up"
    assert total(0, 0, 0)["trend"] == "steady"


def test_too_early_with_one_earlier_week():
    assert weekly([5, 1], start_date=back(1))["trend"] == "early"
    assert weekly([5, 1, 1], start_date=back(2))["trend"] == "better"


def test_a_part_first_week_is_shown_but_not_averaged():
    start = (date.fromisoformat(back(2)) + timedelta(days=5)).isoformat()  # that week's Saturday
    r = weekly([3, 3, 0], frequency="weekly", per_week=3, start_date=start)
    assert r["weeks"][5] is not None
    assert r["trend"] == "early"  # only one full earlier week


def test_unfinished_week_has_figures_so_far_and_no_trend():
    r = habit_report(spec(), days(W, 0, 1) | days(back(1), 0) | days(back(2), 0), W, "2026-12-16")
    assert r["weeks"][-1] == {"week": W, "value": 2, "of": 3}
    assert r["trend"] is None


def test_habit_that_starts_after_the_week():
    r = habit_report(spec(start_date="2026-12-25"), {}, W, SUN)
    assert r["weeks"] == [None] * 8 and r["trend"] == "early"


def test_report_text():
    goal = {"name": "Run", "polarity": "good", "unit": None, **weekly([3, 1, 1], start_date=back(2))}
    slips = {"name": "Late\nsnacks", "polarity": "bad", "unit": None,
             **weekly([1, 3, 3], frequency="weekly", per_week=2, polarity="bad", start_date=back(2))}
    total = {"name": "Coffee", "polarity": "good", "unit": "cups", **habit_report(
        spec(kind="numeric", start_date=W), {W: 2.0}, W, SUN)}
    lines = report_text([goal, slips, total]).splitlines()
    assert lines[0] == "- Run (good habit), goals met each week: 1/7, 1/7, 3/7. Trend: getting better"
    assert lines[1] == ("- Late snacks (bad habit), slip days each week, at most 2 allowed: 3, 3, 1. "
                        "Trend: getting better")
    assert lines[2] == "- Coffee (tracked only), total each week in cups: 2. Trend: too early to tell"
