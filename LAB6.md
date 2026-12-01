# ЛР №6. Мониторинг отеля — вариант 7

## Что реализовано

Приложение → Micrometer → HTTP `/metrics` → Prometheus → PromQL → Grafana.

Сохранены Checkstyle, логирование SLF4J/Logback, JUnit и сборка JAR.
Новые зависимости `micrometer-core` и `micrometer-registry-prometheus` версии
1.13.6 работают с используемой Java 11. HTTP-сервер — стандартный JDK HttpServer.
Мониторинг запускается отдельным режимом; обычный запуск JAR сохраняет демонстрацию ЛР №5.

## Запуск на этом Mac

Из корня проекта:

```bash
# Сервисы уже установлены. На другом Mac сначала:
# brew install prometheus grafana
mvn verify
./scripts/start-monitoring.sh
```

Адреса:

- Приложение и кнопки операций: http://localhost:8081
- Метрики: http://localhost:8081/metrics
- Prometheus Targets: http://localhost:9090/targets
- Prometheus запросы: http://localhost:9090/query
- Grafana Dashboard: http://localhost:3000/d/hotel-monitoring
- Jenkins: http://localhost:8080 (запускается отдельно).

В Grafana dashboard доступен без входа с правами просмотра.
Для администрирования новой локальной Grafana используется первоначальный вход admin/admin
с предложением сменить пароль. Данные изолированы от других установок Grafana.
Все три сервиса слушают только loopback. Порты не конфликтуют с Jenkins.

Проверить и остановить:

```bash
python3 scripts/monitoring.py status
./scripts/stop-monitoring.sh
```

Не выполняйте `mvn clean` при работающем стеке: его файлы, PID и данные лежат в `target`.
Для полной пересборки сначала остановите стек:

```bash
./scripts/stop-monitoring.sh
mvn clean verify
./scripts/start-monitoring.sh
```

`clean` удалит и локальную историю Prometheus/Grafana. Конфигурация и dashboard
останутся в Git и восстановятся при следующем запуске. Для сохранения истории
используйте `mvn verify` без `clean`. При перезапуске приложения счётчики начинаются с нуля.

## Демонстрация без подстановки значений

1. Откройте `/metrics`: счётчики изначально нулевые.
2. В Prometheus Targets покажите `hotel`, статус UP и scrape URL `127.0.0.1:8081/metrics`.
3. Выполните в Prometheus запрос `application_operations_total{job="hotel"}`.
4. Откройте dashboard Grafana. В нём 8 панелей: всего попыток, успехи,
   все отклонения, занятый номер, операции во времени, результаты бронирований,
   средняя длительность и операции в секунду.
5. На странице приложения трижды нажмите «Создать бронирование».
   Каждый раз сервис создаёт бронь нового номера на одинаковый период.
6. Нажмите «Занятый номер»: сервис пытается повторно забронировать последний номер
   на пересекающиеся даты, отклоняет бронь и возвращает HTTP 409.
7. Нажмите «Ошибка операции»: сервис получает null, отклоняет его и возвращает HTTP 400.
8. Через 5–10 секунд покажите новые значения в Prometheus и Grafana.
   Изменение: попытки +5, успехи +3, все отклонения +2, конфликты +1,
   технические/входные ошибки +1. В репозитории сохраняются только 3 брони.
9. В `target/monitoring/application.log` покажите INFO, WARN и ERROR этих же событий.
10. Сравните: лог сообщает подробности отдельного события, мониторинг — числовые показатели во времени.

Первый конфликт без предварительной успешной брони возвращает подсказку HTTP 400
и не вызывает сервис. Нажатия, HTTP-опросы /metrics и /health сами по себе не считаются бронированиями.
Кнопки отправляют настоящие POST-запросы, а не изменяют счётчики напрямую.
Даты демонстрации фиксированы для воспроизводимости проверки пересечения.

Аналогичная демонстрация из терминала:

```bash
curl -X POST http://localhost:8081/demo/success
curl -X POST http://localhost:8081/demo/conflict
curl -X POST http://localhost:8081/demo/error
```

Автоматическая сквозная проверка (делает 5 реальных попыток и проверяет дельты):

```bash
python3 scripts/verify-monitoring.py
```

Результат записывается в `target/monitoring/verification.json`.

## Метрики и индивидуальный вариант 7

| Метрика Prometheus | Значение |
|---|---|
| `application_operations_total` | Все вызовы операции бронирования |
| `application_operations_success_total` | Успешные сохранения |
| `application_operations_error_total` | Все отклонённые/неуспешные попытки, включая занятый номер |
| `hotel_booking_conflicts_total` | Только попытки занять уже занятый номер |
| `hotel_bookings_total{outcome="success"}` | Успешные бронирования |
| `hotel_bookings_total{outcome="conflict"}` | Конфликт занятого номера |
| `hotel_bookings_total{outcome="error"}` | Ошибка операции, кроме конфликта |
| `hotel_booking_duration_seconds_count` | Число измеренных операций |
| `hotel_booking_duration_seconds_sum` | Суммарная длительность в секундах |

Общие ошибки включают конфликты: total = success + error.
Для индивидуального разбиения: total = success + conflict + error по метрике hotel_bookings.
Это два представления одних событий; их нельзя складывать друг с другом.
Все счётчики регистрируются заранее: ноль виден ещё до первой операции.
Timer измеряет и успешные, и отклонённые операции в блоке finally.

## PromQL для защиты

```promql
up{job="hotel"}
application_operations_total{job="hotel"}
application_operations_success_total{job="hotel"}
application_operations_error_total{job="hotel"}
hotel_bookings_total{job="hotel",outcome="conflict"}
hotel_bookings_total{job="hotel",outcome="error"}
rate(application_operations_total{job="hotel"}[1m])
rate(hotel_booking_duration_seconds_sum{job="hotel"}[1m])
  / clamp_min(rate(hotel_booking_duration_seconds_count{job="hotel"}[1m]), 0.000001)
```

`up=1` — Prometheus успешно получил метрики. Scrape каждые 5 секунд.
Для rate нужны минимум две точки наблюдения; график сначала может быть пустым.
Grafana получает данные от Prometheus через datasource `hotel-prometheus`,
а не напрямую из Java. После операции дождитесь очередного scrape и обновления dashboard.

## Где искать реализацию

- `pom.xml` — Micrometer и Prometheus registry; зависимости копируются в target/lib.
- `BookingMetrics.java` — регистрация Counter и Timer.
- `BookingService.java` — реальные точки обновления счётчиков, логирование и валидация.
- `RoomOccupiedException.java` — отличает конфликт от ошибки сохранения.
- `MonitoringServer.java` — HTTP /metrics, /health и демонстрационные операции.
- `monitoring.html` — кнопки операций и текущие метрики.
- `monitoring/prometheus.yml` — target и интервал опроса.
- `monitoring/grafana/provisioning` — datasource и автоматическая загрузка dashboard.
- `monitoring/grafana/dashboards/hotel.json` — 8 настоящих панелей с PromQL.
- `scripts/monitoring.py` — локальный запуск и остановка сервисов.

## Git и Jenkins

Pipeline получает Jenkinsfile из Git и выполняет Build → Static Analysis → Test →
Package → Verify JAR. После сборки публикуются JUnit-результаты и архивируются
JAR вместе с зависимостями target/lib. Теперь всего 9 тестов, включая проверку
счётчиков разных исходов, ошибки репозитория и HTTP endpoint.

После изменения кода выполните commit/push и дождитесь автоматического запуска:

```bash
git add pom.xml Jenkinsfile src monitoring scripts LAB6.md README.md
git commit -m "Add hotel monitoring with Prometheus and Grafana"
git push
```

В Jenkins покажите причину запуска SCM, commit, все успешные этапы, тесты и артефакты.
Pipeline сам не разворачивает долгоживущие сервисы. После успешной сборки
перезапустите локальное приложение приведёнными выше командами и повторите операции.
В Jenkins clean не добавлен, чтобы он не удалял свои отчёты до публикации.

Для ручного запуска только Java-приложения:

```bash
java -jar target/hotel-booking-system-1.0-SNAPSHOT.jar --monitor 8081
```

При переносе JAR сохраняйте рядом папку lib. Временные данные и логи лежат
в target и исключены существующим .gitignore.

## Короткое объяснение преподавателю

«Я добавил мониторинг работающего сервиса бронирования. Micrometer хранит счётчики
попыток, успехов, конфликтов и ошибок, а HTTP endpoint публикует их в формате
Prometheus. Prometheus собирает данные каждые 5 секунд, Grafana отображает их
на dashboard. Вариант 7 представлен отдельными исходами бронирования. После
реальных операций меняются и метрики, и логи; тесты и Jenkins проверяют,
что добавление мониторинга не нарушило проект».

## Документация использованных инструментов

- https://docs.micrometer.io/micrometer/reference/implementations/prometheus.html
- https://prometheus.io/docs/prometheus/latest/configuration/configuration/
- https://grafana.com/docs/grafana/latest/administration/provisioning/
