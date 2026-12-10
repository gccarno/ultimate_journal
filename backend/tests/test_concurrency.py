from concurrent.futures import ThreadPoolExecutor


def test_parallel_reads_do_not_fail(client):
    ids = [client.post("/api/habits", json={"name": f"H{i}", "kind": "boolean", "frequency": "daily",
                                            "start_date": "2026-11-01"}).json()["id"] for i in range(4)]

    def grid(i):
        return client.get(f"/api/habits/{ids[i % 4]}/grid?start=2026-11-05&end=2026-12-09").status_code

    with ThreadPoolExecutor(8) as pool:
        codes = list(pool.map(grid, range(32)))
    assert codes == [200] * 32
