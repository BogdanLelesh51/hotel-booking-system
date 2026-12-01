#!/usr/bin/env python3
"""Local LR6 stack. Runtime data and logs stay under ignored target/monitoring."""
import argparse
import json
import os
from pathlib import Path
import shutil
import signal
import socket
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
RUNTIME = ROOT / 'target' / 'monitoring'
JAR = ROOT / 'target' / 'hotel-booking-system-1.0-SNAPSHOT.jar'
URLS = {'application': 'http://127.0.0.1:8081/health',
        'prometheus': 'http://127.0.0.1:9090/-/ready',
        'grafana': 'http://127.0.0.1:3000/api/health'}


def get(url):
    with urllib.request.urlopen(url, timeout=3) as response:
        return response.read().decode()


def owned_pid(name):
    file = RUNTIME / (name + '.pid')
    if not file.exists():
        return None
    pid = int(file.read_text())
    command = subprocess.run(['ps', '-p', str(pid), '-o', 'command='],
                             capture_output=True, text=True).stdout
    marker = str(JAR) if name == 'application' else str(RUNTIME)
    return pid if marker in command else None


def stop():
    for name in reversed(list(URLS)):
        pid = owned_pid(name)
        if pid:
            os.kill(pid, signal.SIGTERM)
            for _ in range(50):
                if not owned_pid(name):
                    break
                time.sleep(0.1)
            print('Остановлен:', name)
        (RUNTIME / (name + '.pid')).unlink(missing_ok=True)


def launch(name, command, env=None):
    log = RUNTIME / (name + '.log')
    with log.open('ab') as output:
        process = subprocess.Popen(command, cwd=ROOT, env=env, stdin=subprocess.DEVNULL,
                                   stdout=output, stderr=subprocess.STDOUT, start_new_session=True)
    (RUNTIME / (name + '.pid')).write_text(str(process.pid))
    for _ in range(120):
        if process.poll() is not None:
            raise RuntimeError(f'{name} завершился. Проверьте {log}')
        try:
            get(URLS[name])
            print('Готов:', name)
            return
        except (OSError, urllib.error.URLError):
            time.sleep(0.5)
    raise RuntimeError(f'{name} не готов. Проверьте {log}')


def start():
    if any(owned_pid(name) for name in URLS):
        raise RuntimeError('Стек уже запущен. Используйте status или stop.')
    for port in (8081, 9090, 3000):
        with socket.socket() as sock:
            if sock.connect_ex(('127.0.0.1', port)) == 0:
                raise RuntimeError(f'Порт {port} занят. Существующий процесс не остановлен.')
    brew = shutil.which('brew')
    if not brew:
        raise RuntimeError('Установите Homebrew, затем: brew install prometheus grafana')
    prefix = Path(subprocess.check_output([brew, '--prefix'], text=True).strip())
    prometheus = prefix / 'opt/prometheus/bin/prometheus'
    grafana = prefix / 'opt/grafana/bin/grafana'
    if not prometheus.exists() or not grafana.exists():
        raise RuntimeError('Выполните: brew install prometheus grafana')
    if not JAR.exists():
        raise RuntimeError('Сначала выполните mvn clean verify')
    RUNTIME.mkdir(parents=True, exist_ok=True)
    for folder in ('grafana/data', 'grafana/logs', 'grafana/plugins', 'prometheus/data'):
        (RUNTIME / folder).mkdir(parents=True, exist_ok=True)
    config = RUNTIME / 'grafana.ini'
    config.write_text(f'''[paths]
data = {RUNTIME / 'grafana/data'}
logs = {RUNTIME / 'grafana/logs'}
plugins = {RUNTIME / 'grafana/plugins'}
provisioning = {ROOT / 'monitoring/grafana/provisioning'}
[server]
http_addr = 127.0.0.1
http_port = 3000
[auth.anonymous]
enabled = true
org_role = Viewer
[analytics]
reporting_enabled = false
check_for_updates = false
[log]
mode = console
level = warn
''')
    env = os.environ.copy()
    env['HOTEL_DASHBOARDS_PATH'] = str(ROOT / 'monitoring/grafana/dashboards')
    try:
        launch('application', [shutil.which('java') or 'java', '-jar', str(JAR), '--monitor', '8081'])
        launch('prometheus', [str(prometheus), '--config.file=' + str(ROOT / 'monitoring/prometheus.yml'),
                              '--storage.tsdb.path=' + str(RUNTIME / 'prometheus/data'),
                              '--storage.tsdb.retention.time=7d', '--web.listen-address=127.0.0.1:9090'])
        launch('grafana', [str(grafana), 'server', '--homepath', str(prefix / 'opt/grafana/share/grafana'),
                           '--config', str(config)], env)
    except Exception:
        stop()
        raise
    print('Приложение: http://localhost:8081')
    print('Prometheus: http://localhost:9090/targets')
    print('Grafana: http://localhost:3000/d/hotel-monitoring')
    print('Дождитесь первого опроса Prometheus (5 секунд).')


def demo():
    print('До:\n' + get('http://127.0.0.1:8081/metrics'))
    for scenario in ('success', 'success', 'success', 'conflict', 'error'):
        request = urllib.request.Request('http://127.0.0.1:8081/demo/' + scenario, method='POST')
        try:
            with urllib.request.urlopen(request) as response:
                print(response.status, response.read().decode())
        except urllib.error.HTTPError as error:
            if error.code not in (400, 409):
                raise
            print(error.code, error.read().decode())
    print('После:\n' + get('http://127.0.0.1:8081/metrics'))
    print('Ожидаемое изменение: попытки +5, успехи +3, отклонения +2, конфликты +1.')


def status():
    for name, url in URLS.items():
        try:
            get(url)
            print(name + ': UP')
        except OSError:
            print(name + ': DOWN')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['start', 'stop', 'status', 'demo'])
    args = parser.parse_args()
    try:
        {'start': start, 'stop': stop, 'status': status, 'demo': demo}[args.action]()
    except (OSError, RuntimeError, subprocess.SubprocessError) as error:
        print(str(error), file=sys.stderr)
        sys.exit(1)
