# Скріншоти до Лабораторної роботи №2 — Valorant Tactical Hub

- **Автор:** Іван Тукало (спеціальність 121 «Інженерія програмного забезпечення», 4 курс)
- **Гілка:** `lab-02/dev-and-deploy`
- **Проєкт GCP / Firebase:** `vth-cnu-tukalo` (`europe-west3`)
- **Live Frontend (Firebase Hosting):** https://vth-cnu-tukalo.web.app
- **Хмарні сервіси (Google Cloud Run):**
  - `roster-service`: https://roster-service-37705189929.europe-west3.run.app
  - `match-analytics-service`: https://match-analytics-service-37705189929.europe-west3.run.app
  - `rank-calculator-service`: https://rank-calculator-service-37705189929.europe-west3.run.app

---

## 1. UML Activity Diagram (Swim Lanes) для сценарію `POST /api/v1/matches/submit` (Завдання 1.1)

Діаграма потоків та умов переходів між `Frontend SPA`, `match-analytics-service`, `roster-service`, `rank-calculator-service` і `analytics_db`, включно з fail-fast валідацією (`401/403`, `409`, `400`) та компенсаційною дією Saga (`POST /api/v1/rosters/{id}/unarchive`).

![UML Activity Diagram — POST /api/v1/matches/submit](./01-activity-diagram-matches-submit.png)

---

## 2. Деплой 3 мікросервісів у Google Cloud Run та підключення Neon PostgreSQL (Завдання 2.1)

Успішне розгортання `rank-calculator-service`, `roster-service` і `match-analytics-service` у регіоні `europe-west3` командою `make deploy-cloud` (разом із Phase 2 Wiring змінної `ANALYTICS_SERVICE_URL`).

![Деплой 3 мікросервісів у Google Cloud Run](./05-deploy-cloud.png)

---

## 3. Збірка та деплой фронтенду у Firebase Hosting (Завдання 2.1)

Збірка SPA через Vite (`vite build --mode cloud`) з автоматичною ін'єкцією реальних URL сервісів Cloud Run та публікація на `https://vth-cnu-tukalo.web.app` командою `make deploy-frontend`.

![Деплой фронтенду у Firebase Hosting](./06-deploy-frontend.jpg)

---

## 4. End-to-End перевірка розгорнутого додатку у хмарі (Завдання 2.1)

Робота живого застосунку за адресою `https://vth-cnu-tukalo.web.app`: після відправки результату матчу ростер `r-101` перейшов у статус `ARCHIVED PHASE`, `match-analytics-service` зберіг матч у Neon PostgreSQL (`analytics_db`), а `rank-calculator-service` повернув розрахунок `+20 RR` (`Tier Status: MAINTAINED`).

![End-to-End перевірка у хмарі — нарахування +20 RR та архівація ростера](./07-cloud-e2e-result.png)
