# Hotel Booking System

## ЛР №6 — Prometheus и Grafana, вариант 7

Реализация и инструкция защиты: [LAB6.md](LAB6.md).
Добавлены Micrometer, HTTP `/metrics`, реальные счётчики бронирований и 8 панелей Grafana.

```bash
mvn verify
./scripts/start-monitoring.sh
python3 scripts/verify-monitoring.py
./scripts/stop-monitoring.sh
```

Приложение: http://localhost:8081 · Prometheus: http://localhost:9090/targets ·
Grafana: http://localhost:3000/d/hotel-monitoring.
В актуальной версии 9 тестов. Перед `mvn clean` сначала остановите стек:
данные и логи мониторинга находятся в `target/monitoring`.

Ниже — сведения предыдущих лабораторных работ.

# Лабораторная работа №2 — вариант 7 «Отель»

## ЛР №5 — Checkstyle и Logging

Актуальная версия содержит 6 JUnit-тестов. Правила Checkstyle находятся в
`checkstyle.xml`; проверяется основной код `src/main/java`. В Jenkinsfile
добавлен этап `Static Analysis` между `Build` и `Test`.

Команды проверки из корня проекта:

```bash
mvn checkstyle:check
mvn test
mvn clean verify
java -jar target/hotel-booking-system-1.0-SNAPSHOT.jar
```

В тестах видны INFO (успешное бронирование), WARN (номер занят) и ERROR
(передано null-бронирование). ERROR в этом тесте ожидаем: тест проверяет
IllegalArgumentException, поэтому общий результат остаётся успешным.

На фазе package runtime-зависимости SLF4J и Logback копируются в `target/lib`,
а JAR содержит ссылки на них в манифесте. При переносе приложения нужно
переносить JAR вместе с соседней папкой `lib`.

По сохранённым журналам Jenkins: №16 и №17 — SUCCESS, №18 и №19 — FAILURE
из-за длинной строки, №20 — SUCCESS после исправления.

Ниже сохранено описание предыдущей ЛР №2; указанные там четыре теста относятся
к её первоначальной версии.

Проект продолжает ЛР №1: `Application` создает бронирования через `BookingService`, который получает `BookingRepository` через конструктор. Сервис запрещает пересечение дат для одного номера. Maven компилирует код, запускает JUnit-тесты и собирает JAR.

## Структура

- `pom.xml` — координаты `com.hotel:hotel-booking-system:1.0-SNAPSHOT`, JUnit 5, плагины Surefire и JAR, Java 11.
- `src/main/java` — приложение, модели, сервис и репозиторий.
- `src/test/java` — тесты бронирования и загрузки ресурса.
- `src/main/resources/hotel.properties` — конфигурация варианта 7.
- `target` — создаваемые Maven классы, отчеты тестов и JAR.

`target` формируется заново при сборке, поэтому файлы внутри него не редактируют. `mvn clean` удаляет этот каталог, а `mvn test` и `mvn package` создают нужные файлы повторно.

## Команды для защиты

Выполнять из каталога `hotel-booking-system` при установленном JDK 11 или новее и Maven:

```bash
mvn clean
mvn compile
mvn test
mvn package
jar tf target/hotel-booking-system-1.0-SNAPSHOT.jar
unzip -p target/hotel-booking-system-1.0-SNAPSHOT.jar hotel.properties
java -jar target/hotel-booking-system-1.0-SNAPSHOT.jar
```

`mvn test` выполняет 4 теста: 3 проверки логики бронирования из ЛР №1 и новую проверку доступности конфигурации. `mvn package` создает `target/hotel-booking-system-1.0-SNAPSHOT.jar`. Команда `jar tf` показывает `hotel.properties` внутри JAR, `unzip -p` показывает его значение `hotel.name=Hotel Booking System`. При запуске JAR приложение печатает название отеля и результат попыток бронирования.

## Индивидуальное задание

Конфигурация находится в `src/main/resources/hotel.properties`. Стандартный `maven-resources-plugin` копирует файл в `target/classes` на фазе обработки ресурсов, а `maven-jar-plugin` помещает его в корень JAR на фазе `package`. `Application` читает файл через classpath и выводит `hotel.name`. Это показывает, что настройка доступна приложению после сборки, а не только из исходного каталога.

## Демонстрация ошибочного теста

Для проверки реакции Maven в `HotelResourceTest` временно заменили ожидаемое имя на `Wrong Hotel Name` и запустили `mvn test`. Результат: `Tests run: 4, Failures: 1`, `BUILD FAILURE`, сообщение `expected: <Wrong Hotel Name> but was: <Hotel Booking System>`. Затем ожидание вернули к правильному значению и повторили сборку.
