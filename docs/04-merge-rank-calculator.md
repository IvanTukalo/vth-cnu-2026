# ADR 004 — Об'єднання `rank-calculator-service` із `match-analytics-service`

**Статус:** Proposed  
**Дата:** 2026-12-10  
**Автор:** Іван Тукало  
**Область:** `match-analytics-service`, `rank-calculator-service`, Google Cloud Run

---

## Контекст (Context)

У поточній реалізації **Valorant Tactical Hub** розгорнуто три окремі мікросервіси на базі Micronaut 5 у Google Cloud Run (`min-instances=0`):

1. **`roster-service` (`:8080`, БД `roster_db`)** — управління драфтом, складами, ролями та машиною станів (`DRAFT` → `LOCKED` → `ARCHIVED`).
2. **`match-analytics-service` (`:8081`, БД `analytics_db`)** — оркестратор прийому результатів матчу (`POST /api/v1/matches/submit`) і збереження історії (`GET /api/v1/matches/history/{playerId}`).
3. **`rank-calculator-service` (`:8082`, без БД)** — безстановий (stateless) сервіс із єдиним внутрішнім ендпоінтом `POST /internal/v1/calculate-rating`, який обчислює `deltaRR` та `tierStatus` за фіксованою детермінованою формулою (`RatingPolicy.defaultCompetitivePolicy`, ~15 рядків чистої Java без БД та зовнішніх API).

У середовищі Cloud Run із політикою `min-instances=0` (запобіжник $0 простою) така декомпозиція створює вузьке місце:
- Кожен запит `POST /api/v1/matches/submit` змушений виконувати **каскадний синхронний ланцюжок** HTTP-викликів (`Frontend` → `match-analytics-service` → `roster-service` → `rank-calculator-service` → `roster-service`).
- Коли контейнери засинають після ~15 хв бездіяльності, **три сервіси прокидаються послідовно (cascading Cold Start)**, що змушує тримати `read-timeout: 25s`, `@Retryable(attempts = "3", delay = "1s", multiplier = "2.0")` у `RankCalculatorClient` і `AbortSignal.timeout(30000)` на фронтенді.
- Для серіалізації та передачі всього 7 примітивних полів (`isWin`, `roundMargin`, `kills`, `deaths`, `assists`, `combatScore`, `isAfk`) витрачається окремий мережевий стрибок (RTT), Docker-образ в Artifact Registry, Cloud Run сервіс і логіка відмовостійкості.

---

## Архітектурний аналіз (4 критерії)

### 1. DDD Bounded Contexts та темп змін (Volatility)
- З погляду доменної моделі, обчислення зміни рейтингу (`deltaRR`, `tierStatus`) за статистикою матчу належить до того ж доменного сценарію, що й фіксація результатів матчу (**Match Results & Rating Calculation**).
- `rank-calculator-service` не має власного життєвого циклу даних або бази даних — єдиним його клієнтом у системі є `match-analytics-service`.
- **Темп змін (Volatility):** зміна контракту `MatchSubmissionRequest` (наприклад, додавання нового параметра перформансу або модифікатора штрафу) **завжди** вимагає синхронної зміни в обох сервісах (`RankCalculationRequest` + `RankCalculatorClient` + `RankController`). За правилом *Common Closure Principle* компоненти, що змінюються разом і з однієї причини, доцільно тримати в межах одного модуля/сервісу.

### 2. Модель масштабованості Scale Cube (осі X, Y, Z)
- **Вісь X (Horizontal Cloning):** при зростанні навантаження на подачу матчів `match-analytics-service` і `rank-calculator-service` масштабуються **у строгому співвідношенні 1:1**, оскільки кожен `POST /matches/submit` викликає `POST /calculate-rating` рівно один раз. Немає потреби масштабувати обчислення рейтингу незалежно від запису матчів (CPU-витрати на 10 арифметичних операцій мізерні порівняно з HTTP/JSON-серіалізацією та JDBC-транзакцією).
- **Вісь Y (Functional Decomposition):** функціональний поділ тут виявився передчасним (*nanoservice* / *over-splitting*): мережевий кордон виник не між незалежними бізнес-можливостями, а навколо однієї чистої функції.
- **Вісь Z (Data Partitioning):** не зачіпається, адже `rank-calculator-service` не зберігає стану, а `analytics_db` залишається єдиним сховищем результатів матчів.

### 3. Мережеві витрати, відмовостійкість та холодний старт (Cold Start)
- Об'єднання усуває **1 синхронний HTTP-стрибок** на критичному шляху кожного `POST /api/v1/matches/submit`, зменшує кількість точок відмови (прибирається ризик падіння через недоступність або тайм-аут `rank-calculator-service` під час релізу чи рестарту).
- У Cloud Run при `min-instances=0` зникає холодний старт третього JVM-контейнера: замість каскадного прогріву 3 бекендів достатньо розбудити лише `roster-service` та `match-analytics-service`.
- Більше не потрібні HTTP-клієнт `RankCalculatorClient`, політика `@Retryable` для рейтингу та окрема фаза деплою `[1/4] Deploying rank-calculator-service` у `Makefile`.

### 4. Когнітивне навантаження та операційна складність
- Кількість бекенд-сервісів і Gradle-модулів зменшується з **3 до 2** (`roster-service`, `match-analytics-service`), спрощується `Makefile` (`SERVICES`), CI/CD пайплайн, Artifact Registry (~80–100 МБ менше образів) і конфігурація змінних оточення (`RANK_CALCULATOR_URL` стає зайвим).
- Водночас модульна структура всередині `match-analytics-service` не деградує, якщо винести `RatingPolicy` у чистий доменний компонент із інжекцією через `jakarta.inject` (`@Singleton`), що зберігає прозору ізольованість бізнес-правил для unit-тестування.

---

## Рішення (Decision)

Пропонується **об'єднати `rank-calculator-service` із `match-analytics-service`** (патерн *Service Consolidation / Modular Monolith* для домену матч-аналітики), зберігши чітке розділення відповідальностей усередині доменного шару:

```text
До (3 сервіси):
  Frontend --(HTTP)--> match-analytics-service --(HTTP @Retryable)--> rank-calculator-service
                                |
                          (HTTP) v
                           roster-service

Після (2 сервіси):
  Frontend --(HTTP)--> match-analytics-service [вбудований @Singleton RatingPolicy / Engine]
                                |
                          (HTTP) v
                           roster-service
```

### Конкретні кроки реалізації (при прийнятті ADR)
1. Перенести доменну логіку `RatingPolicy` (разом із конфігурованими вагами через `application.yml` / `@ConfigurationProperties` — що ідеально узгоджується з архітектурою DI) у пакет `ua.cdu.edu.fotius.fspm.valorant.analytics.domain.service` всередині `match-analytics-service`.
2. У `MatchApplicationService` замінити виклик HTTP-клієнта `RankCalculatorClient` на прямий виклик інжектованого `@Singleton` інтерфейсу/біна `RatingPolicy`.
3. Зберегти без змін публічні контракти `POST /api/v1/matches/submit` і `GET /api/v1/matches/history/{playerId}`, а також схему `analytics_db`.
4. Видалити мережевий клієнт `RankCalculatorClient`, внутрішній ендпоінт `POST /internal/v1/calculate-rating` та окремий Cloud Run сервіс `rank-calculator-service` із `Makefile` і `settings.gradle.kts`.

---

## Наслідки (Trade-offs)

### Переваги (+)
- **Менша затримка (Latency) та швидший Cold Start:** мінус один мережевий RTT і мінус один холодний старт JVM-контейнера в Cloud Run.
- **Вища відмовостійкість:** неможливі часткові відмови чи таймаути між оркестратором матчу й калькулятором рейтингу (виклик стає локальним викликом методу в пам'яті).
- **Простіший DevOps і нижчі витрати квот:** мінус один Docker-образ в Artifact Registry, мінус один сервіс у Cloud Run, простіша оркестрація в `Makefile` та GitHub Actions CI.
- **Спрощене наскрізне тестування:** тестування розрахунку рейтингу разом із записом матчу більше не потребує підміни `RankCalculatorClient` через `@MockBean`.

### Свідомо прийняті компроміси / Мінуси (-)
- **Втрата незалежного релізу формули рейтингу:** зміна коефіцієнтів або алгоритму нарахування RR вимагає перезбірки й повторного деплою всього `match-analytics-service` (проте на поточному етапі вони все одно змінюються разом).
- **Спільний процес і пул ресурсів:** важкі обчислення рейтингу потенційно ділитимуть CPU/RAM із I/O-обробкою HTTP-запитів та записом у `analytics_db`.
- **Зворотне виділення потребуватиме екстракції порту:** якщо формула виросте у складний сервіс, доведеться знову винести реалізацію за інтерфейсом `RatingPolicy` у мережевий адаптер.

### Критерії перегляду (коли варто повернути окремий сервіс)
Повторне виділення `rank-calculator-service` стане виправданим, якщо:
1. Алгоритм рейтингу перейде на важку ML/MMR-модель або інший стек (наприклад, Python/gRPC), який потребуватиме GPU/більше RAM і незалежного горизонтального масштабування за віссю X.
2. Калькулятором рейтингу почнуть користуватися інші сервіси (наприклад, окремий сервіс турнірів або таблиць лідерів).
