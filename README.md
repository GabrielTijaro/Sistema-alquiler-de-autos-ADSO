# Vehicle Rental Management System (ADSO — Group 06)

Operational web and backend system for managing a vehicle rental fleet, customers, rental contracts, overdue penalties, and invoicing.

* **Program:** Software Analysis and Development (ADSO) — SENA Regional Huila (CIES)
* **Cohort (`Ficha`):** `3239188` | **Group:** Group 06
* **Authors:** Gabriel Tijaro Jiménez, Juan Camilo Gaitán
* **Tech Stack:** Java 17, Built-in `HttpServer`, JDBC (MySQL 8.0), Modular Vanilla JS + Tailwind CSS, Docker Compose

---

## 1. Repository Structure

```text
.
├── backend/
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/mycompany/alquiler_autosv2/
│       │   ├── Database.java         # Root .env loader, JDBC pool, PBKDF2-HMAC-SHA256 hashing
│       │   ├── WebServer.java        # HTTP server, REST API, RBAC sessions, /config.js, static files
│       │   ├── Vehicle.java          # Fleet entity & daily rate calculation
│       │   ├── LuxuryVehicle.java    # Polymorphic luxury surcharge
│       │   ├── Customer.java         # Customer entity
│       │   ├── Rental.java           # Rental lifecycle, extensions, overdue penalty calculation
│       │   ├── User.java             # Operator account model
│       │   ├── Company.java          # In-memory domain coordinator
│       │   └── Alquiler_autosv2.java # Legacy CLI entry point
│       └── test/java/com/mycompany/alquiler_autosv2/
│           └── RentalModelTest.java  # Domain & billing unit tests
├── frontend/
│   ├── index.html                    # Semantic HTML shell
│   └── src/
│       ├── css/styles.css            # Custom styles, dark color-scheme, print layout
│       └── js/
│           ├── theme-init.js         # Initial theme application
│           ├── tailwind-config.js    # Tailwind CSS theme tokens
│           ├── dom.js                # Safe DOM node builders (no innerHTML), toasts, formatters
│           ├── api.js                # Fetch client reading public /config.js
│           ├── invoice.js            # Invoice view & jsPDF export
│           └── app.js                # Session handling, RBAC UI, view renderers, forms
├── docker/
│   ├── docker-compose.yml            # MySQL 8.0 service reading root .env
│   └── init/
│       └── 01_vehicle_rental.sql     # Schema and seed data loaded on container initialization
├── .env.example                      # Centralized environment template
├── .gitignore                        # Excludes .env, target/, compiled artifacts
└── README.md
```

---

## 2. Environment Variables (`.env`)

All components read configuration from a **single `.env` file located at the repository root**. Never create nested `.env` files inside `backend/` or `frontend/`, and never commit `.env`.

1. Copy `.env.example` to `.env` at the root:
   ```bash
   cp .env.example .env
   ```
   *(PowerShell: `Copy-Item .env.example .env`)*

2. Edit `.env` with your local values:
   * **Docker & MySQL:** `MYSQL_DATABASE`, `MYSQL_USER`, `MYSQL_PASSWORD`, `MYSQL_ROOT_PASSWORD`, `DB_HOST`, `DB_PORT`
   * **Backend (JDBC & HTTP):** `DB_URL`, `DB_USER`, `DB_PASS`, `PORT`, `FRONTEND_DIR`
   * **Frontend (Public only):** `FRONTEND_API_URL` (leave empty for same-origin requests or set the public backend URL)

### Secret Isolation
* `Database.java` reads `DB_URL`, `DB_USER`, and `DB_PASS` strictly from environment variables or the root `.env` file (no hardcoded credentials in source code).
* `WebServer.java` exposes `/config.js` containing **only** `window.APP_CONFIG = { API_BASE_URL }`. Database credentials and server internals are never sent to the browser.

---

## 3. Running the Full Stack

### Step 1: Start the Database Container (Docker)
From the repository root:
```bash
docker compose --env-file .env -f docker/docker-compose.yml up -d
```
MySQL 8.0 starts on the port configured in `DB_PORT` (default `3307`) and automatically executes `docker/init/01_vehicle_rental.sql` on first startup.

Verify the container is healthy:
```bash
docker compose --env-file .env -f docker/docker-compose.yml ps
```

### Step 2: Build and Start the Backend (Java 17)
Using Maven (from `backend/`):
```bash
cd backend
mvn compile exec:java
```

Or using `javac` / `java` directly (from the repository root, with `mysql-connector-j` in the classpath):
```bash
javac -encoding UTF-8 -d backend/target/classes backend/src/main/java/com/mycompany/alquiler_autosv2/*.java
java -cp "backend/target/classes:/path/to/mysql-connector-j.jar" com.mycompany.alquiler_autosv2.WebServer
```

### Step 3: Access the Frontend
Once the backend prints `http://localhost:8080`, open your browser at:
* **http://localhost:8080**

The Java server serves `frontend/index.html`, `frontend/src/css/*`, `frontend/src/js/*`, and `/config.js` directly.

### Running Domain Unit Tests
```bash
javac -encoding UTF-8 -d backend/target/classes backend/src/main/java/com/mycompany/alquiler_autosv2/*.java
javac -encoding UTF-8 -cp backend/target/classes -d backend/target/test-classes backend/src/test/java/com/mycompany/alquiler_autosv2/*.java
java -cp "backend/target/classes:backend/target/test-classes" com.mycompany.alquiler_autosv2.RentalModelTest
```

---

## 4. Seed Operator Accounts (`RNF-05`)

| Username | Password | Operator Name | Role |
| :--- | :---: | :--- | :---: |
| `lmendez` | `admin123` | Laura Méndez | `ADMIN` |
| `crojas` | `emp123` | Carlos Rojas | `EMPLOYEE` |
| `dtorres` | `cash123` | Diana Torres | `CASHIER` |

---

## 5. SRS Traceability Matrix

Traceability follows `REQUERIMIENTOS DEL SISTEMA.pdf` as the authoritative specification:

| SRS Code | Description | Implementation |
| :--- | :--- | :--- |
| `RF-01` / `HU-01`, `HU-03` | Fleet registration, rate validation (`RN-02`), logical deactivation | `Vehicle.java`, `LuxuryVehicle.java`, `WebServer` (`/api/vehicles`, `/api/vehicles/status`) |
| `RF-02` / `HU-02` | Vehicle availability search and filtering (`RN-01`) | `WebServer` (`/api/state`), `frontend/src/js/app.js` |
| `RF-03` / `HU-04`, `HU-05` | Customer registration & unique document/phone validation (`RN-03`) | `Customer.java`, `WebServer` (`/api/customers`), `frontend/src/js/app.js` |
| `RF-04` / `HU-06` | Rental contract creation (`RN-01`, `RN-02`) | `Rental.java`, `WebServer` (`/api/rentals`) |
| `RF-08` / `HU-07` | Active rental term extension (`RN-02`) | `WebServer` (`/api/rentals/extend`) |
| `RF-05` / `HU-08` | Vehicle return registration and inventory release | `Rental.java`, `WebServer` (`/api/rentals/return`) |
| `RF-06` / `HU-09` | Overdue penalty calculation (`RN-04`, COP 50,000/day) | `Rental.java`, `WebServer` (`/api/rentals/return`) |
| `RF-07` / `HU-10` | Invoice breakdown with tax base, 19% included IVA, and PDF export | `frontend/src/js/invoice.js` |
| `RNF-05` | Role-based authentication and access control (`ADMIN`, `EMPLOYEE`, `CASHIER`) | `Database.java` (PBKDF2), `WebServer.java` (`SESSIONS`, `requireRole`) |
