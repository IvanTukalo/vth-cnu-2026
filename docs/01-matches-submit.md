# UML Activity Diagram (Swim Lanes) — `POST /api/v1/matches/submit`

Наскрізна діаграма діяльності (UML Activity Diagram) із доріжками відповідальності (**Swim Lanes**) описує повний сценарій фіксації результатів матчу в **Valorant Tactical Hub** — від кліку користувача у SPA до локальної транзакції в PostgreSQL та оркестрованої компенсації (Saga).

## Візуалізація діаграми

![UML Activity Diagram — POST /api/v1/matches/submit](./01-matches-submit.png)

## Доріжки відповідальності (Swim Lanes)

1. **`Frontend SPA (Client)`** — ініціює запит за гіперпосиланням `_links.submit_match` (HATEOAS), відображає помилки (`400`, `401`, `409`, `500`), рендерить результат `deltaRR` після перевірки `isValidMatchResult()` та виконує Re-GET (`GET /api/v1/rosters/{rosterId}`), щоб оновити UI у стан `ARCHIVED`.
2. **`match-analytics-service`** — оркеструє сценарій подачі матчу: перевіряє заголовок `Authorization: Bearer ...`, виконує *fail-fast* перевірку ростера, викликає сервіс розрахунку рейтингу, ініціює архівацію складу до відкриття локальної транзакції та запускає компенсуючий відкат у разі збою БД.
3. **`roster-service`** — перевіряє Bearer-токен через `JwtAuthenticationFilter`, повертає стан ростера (`DRAFT` / `LOCKED` / `ARCHIVED`), виконує переходи `archive()` та `unarchive()` (`204 No Content`), а також блокує повторну архівацію статусом `409 Conflict`.
4. **`rank-calculator-service`** — безстановий доменний сервіс (`POST /internal/v1/calculate-rating`), який валідує `MatchStats` та обчислює `deltaRR` і `tierStatus` за правилами `RatingPolicy`.
5. **`analytics_db`** — база даних `match-analytics-service`, де в межах однієї JDBI-транзакції виконується запис у таблиці `matches` та `match_players` (`COMMIT` або `ROLLBACK`).

## Ключові розгалуження (`[guard conditions]`)

- **Валідація JWT-токена:** відсутній або не-Bearer заголовок `Authorization` → `401 Unauthorized`; відмова у `JwtAuthenticationFilter` в `roster-service` → `401 / 403`.
- **Перевірка статусу ростера (fail-fast та під час архівації):**
  - `[status == ARCHIVED]` → `409 Conflict` (`ROSTER_ALREADY_ARCHIVED`);
  - `[status == DRAFT або 404 не знайдено]` → `400 Bad Request` (`ROSTER_NOT_LOCKED` / `ROSTER_NOT_FOUND`);
  - `[status == LOCKED]` → перехід до розрахунку рейтингу й архівації.
- **Збереження в `analytics_db` (Saga):**
  - `[Помилка запису / ROLLBACK]` → компенсуючий виклик `POST /api/v1/rosters/{rosterId}/unarchive` (`204 No Content`) → `500 Internal Server Error`;
  - `[COMMIT успішний]` → `200 OK` (`matchId`, `deltaRR`, `tierStatus`) → Re-GET `GET /api/v1/rosters/{rosterId}`.

## Вихідний код PlantUML

```plantuml
@startuml
skinparam defaultFontSize 16
skinparam shadowing false
skinparam monochrome true
skinparam ActivityBorderColor #222222
skinparam SwimlaneBorderColor #333333
skinparam SwimlaneTitleFontStyle bold
skinparam ArrowColor #222222

|Frontend SPA (Client)|
start
:Натиснути «Submit Game Result»\n(href і method із _links.submit_match);
:POST /api/v1/matches/submit\n(Authorization: Bearer <token>,\nMatchSubmissionRequest);

|match-analytics-service|
:Перевірити заголовок Authorization;
if (Header починається\nз "Bearer "?) then ([Header відсутній / не Bearer])
  :Повернути 401 Unauthorized;
  |Frontend SPA (Client)|
  :Показати помилку 401;
  stop
else ([Токен присутній])
  |match-analytics-service|
  :GET /api/v1/rosters/{rosterId}\n(@Retryable: 3 спроби, delay 1s);
endif

|roster-service|
:JwtAuthenticationFilter:\nперевірити Bearer-токен;
if (Токен валідний?) then ([Невалідний / відсутній])
  :Повернути HTTP 401 / 403;
  |match-analytics-service|
  :Обробити помилку авторизації\n(400 / 401 / 403);
  |Frontend SPA (Client)|
  :Показати помилку авторизації;
  stop
else ([Токен валідний])
  |roster-service|
  :Отримати Roster із roster_db;\nповернути 200 OK (або 404 Not Found);
endif

|match-analytics-service|
:Fail-fast перевірка статусу ростера;
if (Статус ростера?) then ([status == ARCHIVED])
  :Повернути 409 Conflict\n(ROSTER_ALREADY_ARCHIVED);
  |Frontend SPA (Client)|
  :Показати «Match Already Submitted» (409);
  stop
elseif (Чи не LOCKED / 404?) then ([status == DRAFT або 404 не знайдено])
  |match-analytics-service|
  :Повернути 400 Bad Request\n(ROSTER_NOT_LOCKED / NOT_FOUND);
  |Frontend SPA (Client)|
  :Показати помилку валідації (400);
  stop
else ([status == LOCKED])
  |match-analytics-service|
  :Згенерувати matchId (UUID);\nPOST /internal/v1/calculate-rating\n(@Retryable: 3 спроби);
endif

|rank-calculator-service|
:Валідувати MatchStats;\nрозрахувати deltaRR і tierStatus\n(RatingPolicy);
:Повернути 200 OK\n(deltaRR, tierStatus);

|match-analytics-service|
:POST /api/v1/rosters/{rosterId}/archive\n(Saga крок 1: архівувати до локальної TX);

|roster-service|
:Roster.archive() ->\nоновити статус на ARCHIVED;
if (Результат архівації?) then ([Вже ARCHIVED -> 409 Conflict])
  :Повернути HTTP 409 Conflict;
  |match-analytics-service|
  :Повернути 409 Conflict (race condition);
  |Frontend SPA (Client)|
  :Показати «Match Already Submitted» (409);
  stop
elseif (Інша помилка?) then ([Помилка 400 / 5xx])
  |roster-service|
  :Повернути помилку клієнту;
  |match-analytics-service|
  :Повернути 400 Bad Request;
  |Frontend SPA (Client)|
  :Показати помилку архівації (400);
  stop
else ([204 No Content])
  |roster-service|
  :Повернути 204 No Content\n(ростер у статусі ARCHIVED);
endif

|match-analytics-service|
:Відкрити локальну транзакцію JDBI\n(Saga крок 2);

|analytics_db|
:BEGIN TRANSACTION:\nINSERT INTO matches (...);\nINSERT INTO match_players (...);
if (Запис у БД успішний?) then ([Помилка запису / ROLLBACK])
  :Відкат транзакції (ROLLBACK);
  |match-analytics-service|
  :Компенсуюча дія Saga:\nPOST /api/v1/rosters/{rosterId}/unarchive;
  |roster-service|
  :Roster.unarchive() ->\nповернути статус у DRAFT (204);
  |match-analytics-service|
  :Повернути 500 Internal Server Error;
  |Frontend SPA (Client)|
  :Показати помилку збереження (500);
  stop
else ([COMMIT успішний])
  |analytics_db|
  :Зафіксувати транзакцію (COMMIT);
endif

|match-analytics-service|
:Повернути 200 OK\n(matchId, deltaRR, tierStatus);

|Frontend SPA (Client)|
:Перевірити isValidMatchResult()\nта відобразити +deltaRR і tierStatus;
:Re-GET: GET /api/v1/rosters/{rosterId}\n(оновити UI та _links);

|roster-service|
:Повернути 200 OK\n(status: ARCHIVED, _links.unarchive);

|Frontend SPA (Client)|
:Оновити екран у статус ARCHIVED PHASE;
stop
@enduml
```
