#!/usr/bin/env python3
"""Exercise real booking operations and verify Prometheus and Grafana values."""
import json
from pathlib import Path
import time
import urllib.error
import urllib.parse
import urllib.request

ROOT = Path(__file__).resolve().parents[1]


def load(url):
    with urllib.request.urlopen(url, timeout=5) as response:
        return json.load(response)


def query(base, metric):
    data = load(base + urllib.parse.quote(metric + '{job="hotel"}'))
    result = data['data']['result']
    assert len(result) == 1, (metric, data)
    return float(result[0]['value'][1])


def snapshot(base):
    return {metric: query(base, metric) for metric in (
        'application_operations_total', 'application_operations_success_total',
        'application_operations_error_total', 'hotel_booking_conflicts_total')}


def main():
    prometheus = 'http://127.0.0.1:9090/api/v1/query?query='
    grafana = 'http://127.0.0.1:3000/api/datasources/proxy/uid/hotel-prometheus/api/v1/query?query='
    targets = load('http://127.0.0.1:9090/api/v1/targets')['data']['activeTargets']
    assert any(t['labels'].get('job') == 'hotel' and t['health'] == 'up' for t in targets)
    before = snapshot(prometheus)
    statuses = []
    for scenario, expected in [('success', 201), ('success', 201), ('success', 201),
                               ('conflict', 409), ('error', 400)]:
        request = urllib.request.Request('http://127.0.0.1:8081/demo/' + scenario, method='POST')
        try:
            with urllib.request.urlopen(request, timeout=5) as response:
                code = response.status
        except urllib.error.HTTPError as error:
            code = error.code
            error.close()
        assert code == expected, (scenario, code, expected)
        statuses.append({'scenario': scenario, 'status': code})
    expected = dict(zip(before, [before[m] + delta for m, delta in zip(before, [5, 3, 2, 1])]))
    for _ in range(20):
        after = snapshot(prometheus)
        if after == expected:
            break
        time.sleep(0.5)
    assert after == expected, (before, after, expected)
    grafana_values = snapshot(grafana)
    assert grafana_values == after, (after, grafana_values)
    assert load('http://127.0.0.1:3000/api/datasources/uid/hotel-prometheus/health')['status'] == 'OK'
    dashboard = load('http://127.0.0.1:3000/api/dashboards/uid/hotel-monitoring')['dashboard']
    assert len(dashboard['panels']) == 8
    evidence = {'before': before, 'operations': statuses, 'after': after,
                'grafana': grafana_values, 'target': 'UP', 'panels': len(dashboard['panels'])}
    destination = ROOT / 'target/monitoring/verification.json'
    destination.write_text(json.dumps(evidence, ensure_ascii=False, indent=2) + '\n')
    print(json.dumps(evidence, ensure_ascii=False, indent=2))
    print('PASS: операции изменили метрики; Prometheus и Grafana получили реальные значения.')


if __name__ == '__main__':
    main()
