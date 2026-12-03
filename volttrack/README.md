# VoltTrack – EV Charging Station Management System

Centralised dashboard for an EV charging network operator: stations, vehicles, charging sessions, tariffs, billing and analytics.
**All charging data is simulated** – there is no real charger, meter or payment-gateway integration.

## Problem & solution
Operators of many chargers need one place to see availability, run sessions, price energy consistently and report on revenue.
VoltTrack provides a Spring Boot REST backend (MySQL) with a vanilla-JS dashboard. Pricing and shared counters are managed centrally
through Java **static** members, while MySQL stays the source of truth.

## Stack
Java 17 · Spring Boot 3.2 (Web, Data JPA, Security, Validation) · MySQL · HTML/CSS/vanilla JS (Fetch API) · Chart.js · Lucide icons · Maven.
(Chart.js, Lucide and Google Fonts load from CDNs, so the browser needs internet.)

## Run it
**Option A – MySQL (default)**
1. Install MySQL 8, make sure it runs on `localhost:3306`.
2. `export DB_USER=root DB_PASSWORD=yourpassword` (defaults: root/root). The `volttrack` database is created automatically; Hibernate creates the tables.
3. `mvn spring-boot:run`
4. Open http://localhost:8080

**Option B – zero-setup demo (in-memory H2, no MySQL needed)**
`mvn spring-boot:run -Dspring-boot.run.profiles=h2`

Demo data (stations, vehicles, ~110 sessions, transactions, tariff history, 2 live sessions) is seeded on first start of an empty database.

## Logins
| Role | Username | Password | Access |
|---|---|---|---|
| Administrator | `admin` | `Admin@123` | everything |
| Operator | `operator` | `Operator@123` | view all, run sessions, register vehicles, payments |

Passwords are stored as BCrypt hashes.

## Architecture
```
Browser (static/index.html + js/app.js)  --JSON/fetch-->  Controller -> Service -> Repository (Spring Data JPA) -> MySQL
                                                                  \-> ChargingNetworkManager (static shared state + shared maths)
com.volttrack: controller/ service/ repository/ entity/ dto/ config/ exception/
```
Controllers are thin; business rules live in services; `GlobalExceptionHandler` returns `{timestamp,status,error,message}`.
Request DTOs (`dto/Requests`) carry Bean-Validation rules; entities are returned directly for reads (password hash is `@JsonIgnore`d).

## Database (JPA entities → tables)
`users`, `stations` (soft delete via `active`), `vehicles`, `tariffs` (one active row, rest are history), `charging_sessions`
(FK vehicle, station, tariff; rate + fee **frozen at start**), `transactions` (1:1 with session; copies rate/fee/energy so history never changes), `activity_logs`.
Unique constraints: station code, vehicle registration, session ref, transaction ref, one transaction per session.

## Static members – where and why  (`service/ChargingNetworkManager.java`)
| Static member | Why static | Used by |
|---|---|---|
| `totalActiveSessions` (AtomicInteger) | one JVM-wide live count | start/stop session → dashboard card |
| `totalSessionsGenerated` (AtomicInteger) | unique, ever-increasing session numbers | `generateSessionReference()` |
| `totalEnergyWh` (AtomicLong) | running network energy total | `simulate-energy` → dashboard card |
| `stationOccupancy` (ConcurrentHashMap) | atomic claim of a station (`tryOccupy`) prevents double-booking races | session start, station JSON `occupancy` |
| `stationSessionCounters` (ConcurrentHashMap) | per-station lifetime usage | station details, utilization report |
| `currentTariff` (volatile snapshot) | one central tariff for all services | `PUT /api/tariffs/current` → every new session |
| `calculateChargingCost / calculateServiceFee / calculateTotalCost` | identical pricing maths everywhere | session simulate/stop, seeder |
| `resolveRate / periodAt` | peak / off-peak / standard rate at a moment | session start, tariff page, dashboard banner |
| `validateChargingEligibility` | station status + connector compatibility rules | `POST /api/sessions/start` |
| `calculateUtilizationPercentage` | shared utilisation formula | reports + dashboard chart |
| `reconcile / snapshotState` | rebuild static state from MySQL | startup, Settings → "Reconcile" |

Per-station/vehicle/session data is **not** static – it lives in entities. Static state is per-JVM, so it is rebuilt from the database at
startup (`NetworkStateService.reconcile`) and can be rebuilt on demand. Running several server instances would need a shared cache
or DB-only reads (documented limitation). Observable effects: change the tariff → next session shows the new rate; start/stop a session →
dashboard active count, station occupancy and energy total change; Settings page shows the static values live.

## Business rules
- No sessions at OFFLINE/MAINTENANCE/OCCUPIED stations; connector must match the vehicle; one active session per vehicle and per station.
- Pricing is frozen at session start (base/peak/off-peak chosen by start time + service fee %). Tariff changes affect new sessions only.
- Simulated energy can't be negative and can't exceed the vehicle's battery capacity.
- Stopping a session with 0 kWh marks it CANCELLED (no transaction); otherwise COMPLETED + a PENDING transaction.
- Payments are simulated: Pay → PAID; "Simulate failed payment" → FAILED (retry allowed). Revenue counts PAID transactions.

## API
Auth: `POST /api/auth/login` (form `username`,`password`), `POST /api/auth/logout`, `GET /api/auth/me`
Dashboard: `GET /api/dashboard`, `GET /api/activity`, `GET /api/network`, `POST /api/network/reconcile` (admin)
Stations: `GET /api/stations?q=&status=&location=`, `GET|PUT|DELETE /api/stations/{id}`, `POST /api/stations` (writes: admin)
Vehicles: `GET /api/vehicles?q=&connector=`, `GET /api/vehicles/{id}`, `GET /api/vehicles/{id}/sessions`, `POST /api/vehicles`, `PUT|DELETE /api/vehicles/{id}` (admin)
Sessions: `GET /api/sessions?status=`, `GET /api/sessions/{id}`, `POST /api/sessions/start {vehicleId,stationId}`, `POST /api/sessions/{id}/simulate-energy {kwh}`, `POST /api/sessions/{id}/stop`
Tariffs: `GET /api/tariffs/current`, `GET /api/tariffs/history`, `PUT /api/tariffs/current` (admin)
Transactions: `GET /api/transactions?status=`, `GET /api/transactions/{id}`, `POST /api/transactions/{id}/pay?simulateFailure=false`
Reports (admin): `GET /api/reports/revenue|energy|utilization|export?from=&to=&stationId=` (export = CSV)
Errors: 400 validation, 401 unauthenticated, 403 forbidden, 404, 409 business conflict.

## Demo workflow
1. Sign in as `admin`. 2. Dashboard: note active sessions (2), energy, revenue, tariff banner. 3. Stations → pick an AVAILABLE CCS2 station (e.g. VT-002).
4. Register a vehicle (or pick TS09EV1002). 5. Start session. 6. "Simulate kWh" a few times – cost updates. 7. Tariffs → raise base rate, publish.
8. Start another session – it uses the new rate; the first keeps its old one. 9. Stop the first session → transaction created. 10. Transactions → Pay, open Invoice → Print.
11. Dashboard: counters, charts and activity changed. 12. Settings: watch the static counters; Reports: filter by date/station, export CSV.

## Known limitations / trade-offs
- Not compiled or run during generation (no Maven/network in the build sandbox) – run `mvn spring-boot:run` and report any error.
- CSRF protection is disabled (same-origin demo). Enable it and send the token before production use.
- Responses reuse entities instead of per-entity response DTOs, to keep the code small; request DTOs are used for all writes.
- Filtering/pagination: filters are server-side; pagination and sorting are client-side (fine for demo-sized data).
- Reports are computed in Java from the DB rows; fine for thousands of rows, move to SQL aggregation for large data.
