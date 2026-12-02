# Fase 6: Programa Funcional — Neiva Rent a Car
## Aplicación Web Operativa Integral (Fase 6)

**Programa de Formación:** Tecnólogo en Análisis y Desarrollo de Software (ADSO)  
**Servicio Nacional de Aprendizaje (SENA):** Regional Huila — Centro de la Industria, la Empresa y los Servicios (CIES)  
**Ficha:** 3239188 | **Grupo:** Grupo 06  
**Autores:** Gabriel Tijaro Jiménez, Juan Camilo Gaitán  
**Instructor Evaluador:** Carlos Julio Cadena  
**Rama de Evaluación:** `develop`  
**Tecnologías:** Java 17 (`com.sun.net.httpserver.HttpServer` + JDBC), MySQL 8, Maven, HTML5, Tailwind CSS (RWD), Vanilla JavaScript (ES6+), jsPDF.

---

## 1. Presentación de la Aplicación Funcional

La **Fase 6 (Programa Funcional)** conecta la interfaz web operativa con un servidor **Java 17 (`WebServer`)** y persistencia real en **MySQL (`vehicle_rental`)**:

* **Autenticación y Sesiones (`HU-00 / RF-00`):** Validación contra MySQL con contraseñas cifradas usando **PBKDF2WithHmacSHA256** con sal aleatoria, cookies de sesión `HttpOnly`, control de acceso por rol (`ADMIN`, `EMPLOYEE`, `CASHIER`) y límite de intentos de inicio de sesión.
* **Panel de Control Dinámico:** Tarjetas KPI en tiempo real (Total Flota, Disponibles, Alquilados, En Mora) y alertas preventivas.
* **Flota con Bajas Lógicas (`HU-01`, `HU-02`, `HU-03`):** Registro de vehículos, búsqueda predictiva (`LIKE`), y acción **"Dar de baja"** que pasa el vehículo a estado `INACTIVE`.
* **Gestión de Clientes (`HU-04`, `HU-05`):** Registro y consulta de arrendatarios con documento, teléfono y dirección.
* **Contratos de Alquiler y Cálculo en COP (`HU-06`, `HU-07`):** Selección de vehículos disponibles, cliente, fechas, cálculo automático del subtotal en COP y extensión de plazos.
* **Devoluciones con Detección Automática de Mora (`HU-08`, `HU-09`):** Detección automática de días de retraso y liquidación de multa por mora ($50.000 COP/día).
* **Facturación Formal (`HU-10 / RF-07`):** Recibo corporativo con desglose de días contratados, recargo de gama alta/lujo, penalización por mora, IVA discriminado (19%) y exportación a PDF.

---

## 2. Cómo Ejecutar el Programa

El panel web (`Fase 6-Programa Funcional/index.html`) consume los endpoints `/api/*` expuestos por `WebServer`, por lo que requiere **MySQL** y el **servidor Java** en ejecución (no funciona abriendo `index.html` directamente con doble clic).

### Paso 1: Levantar MySQL e importar la base de datos

Con Docker (puerto `3307`):
```bash
docker run -d --name db-mysql \
  -e MYSQL_ROOT_PASSWORD=tu_clave_segura \
  -e MYSQL_DATABASE=vehicle_rental \
  -p 3307:3306 mysql:8
```

Espera unos segundos a que MySQL inicie e importa el esquema y los datos semilla de Fase 4:
```bash
docker exec -i db-mysql mysql -uroot -ptu_clave_segura vehicle_rental < "Fase 4/vehicle_rental.sql"
```
*(Si usas un MySQL local ya instalado, ajusta `DB_URL` en `.env` al puerto correspondiente, por ejemplo `3306`).*

### Paso 2: Configurar variables de entorno

Copia la plantilla `.env.example` en la raíz del repositorio y asigna la contraseña real de tu base de datos:
```bash
cp .env.example .env
```

Edita `.env`:
```env
DB_URL=jdbc:mysql://localhost:3307/vehicle_rental?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=America/Bogota&characterEncoding=UTF-8
DB_USER=root
DB_PASS=tu_clave_segura
PORT=8080
```

### Paso 3: Compilar y ejecutar `WebServer`

Con Maven:
```bash
mvn compile exec:java
```

O manualmente con `javac` y `java` (apuntando al conector `mysql-connector-j`):
```bash
mkdir -p target/classes
javac -d target/classes -cp "$HOME/.m2/repository/com/mysql/mysql-connector-j/9.7.0/mysql-connector-j-9.7.0.jar" src/main/java/com/mycompany/alquiler_autosv2/*.java
java -cp "target/classes:$HOME/.m2/repository/com/mysql/mysql-connector-j/9.7.0/mysql-connector-j-9.7.0.jar" com.mycompany.alquiler_autosv2.WebServer
```

Una vez iniciado, abre en tu navegador:
**`http://localhost:8080`**

---

## 3. Credenciales de Acceso para la Evaluación (`HU-00`)

| Usuario | Contraseña | Nombre del Operador | Rol Asignado |
| :--- | :---: | :--- | :---: |
| **`lmendez`** | `admin123` | Laura Méndez | **Administradora (`ADMIN`)** |
| **`crojas`** | `emp123` | Carlos Rojas | **Asesor / Empleado (`EMPLOYEE`)** |
| **`dtorres`** | `cash123` | Diana Torres | **Cajera (`CASHIER`)** |

---

## 4. Guía Rápida de Pruebas para la Sustentación

1. **Ingreso y Revisión de Flota:**
   * Inicia sesión con `lmendez` / `admin123`.
   * Revisa en **Gestión de Flota** el buscador en tiempo real y prueba **"Dar de baja"** sobre un vehículo disponible para verificar el paso a estado `INACTIVE`.
2. **Registrar un Nuevo Alquiler (`HU-06`):**
   * Ve a **Alquileres y Contratos**, selecciona un vehículo disponible, un cliente y las fechas para emitir el contrato.
3. **Registrar Devolución con Mora y Factura (`HU-08`, `HU-09`, `HU-10`):**
   * En un contrato con fecha vencida, haz clic en **"Recibir / Retorno"** para liquidar la mora ($50.000 COP/día) y generar la factura con desglose de base gravable e IVA incluido (19%) lista para imprimir o guardar en PDF.

---

## 5. Arquitectura por Capas y Pruebas

### Decisión técnica del servidor
Se utiliza `com.sun.net.httpserver.HttpServer` incluido en el JDK de Java 17 para evitar dependencias de frameworks pesados y mantener control explícito sobre transacciones SQL, sesiones `HttpOnly` y serialización JSON.

* **Presentación (`Fase 6-Programa Funcional/index.html`):** SPA operativa en HTML5, Tailwind CSS y JavaScript que consume `/api/*`.
* **Controlador HTTP (`WebServer.java`):** Enrutamiento REST, autenticación/RBAC y coordinación de transacciones.
* **Modelo POO (`Vehicle`, `LuxuryVehicle`, `Rental`, `Customer`, `User`):** Reglas de dominio compartidas entre la Fase 3 y la Fase 6 (polimorfismo de tarifas en `LuxuryVehicle`, disponibilidad, cálculo de días de mora y recargos en `Rental`).
* **Persistencia (`Database.java` + MySQL 8):** Conexión JDBC configurada por variables de entorno (`.env`) y contraseñas cifradas con `PBKDF2WithHmacSHA256`.

### Ejecutar pruebas unitarias del modelo
```bash
mkdir -p target/test-classes
javac -d target/classes -cp "$HOME/.m2/repository/com/mysql/mysql-connector-j/9.7.0/mysql-connector-j-9.7.0.jar" src/main/java/com/mycompany/alquiler_autosv2/*.java
javac -d target/test-classes -cp target/classes src/test/java/com/mycompany/alquiler_autosv2/RentalModelTest.java
java -cp target/classes:target/test-classes com.mycompany.alquiler_autosv2.RentalModelTest
```

---

## 6. Matriz de Trazabilidad Técnica (Fase 1 a Fase 6)

| Módulo Visual | Historia de Usuario | Requisito Funcional | Tabla BD (Fase 4) | Funcionalidad Implementada |
| :--- | :---: | :---: | :--- | :--- |
| **Login** | `HU-00` | `RF-00` | `users` | Autenticación PBKDF2 con roles `ADMIN`, `EMPLOYEE`, `CASHIER`. |
| **Flota** | `HU-01`, `HU-02` | `RF-01`, `RF-02` | `vehicles`, `vehicle_types` | CRUD de vehículos y búsqueda predictiva con coincidencia parcial. |
| **Baja Lógica** | `HU-03` | `RF-01` | `vehicles.status` | Desactivación lógica a estado `INACTIVE` con modal protector. |
| **Clientes** | `HU-04`, `HU-05` | `RF-03` | `customers` | Registro y consulta con documento, teléfono y dirección. |
| **Contratos** | `HU-06`, `HU-07` | `RF-04`, `RF-08` | `rentals` | Creación de contrato con fechas y extensión de días pactados. |
| **Devoluciones** | `HU-08` | `RF-05` | `rentals.return_date` | Cierre de contrato y retorno del vehículo a `AVAILABLE`. |
| **Penalizaciones**| `HU-09` | `RF-06` | `penalties` | Detección automática de mora y cobro de penalización ($50.000 COP/d). |
| **Facturación** | `HU-10` | `RF-07` | `invoices`, `v_invoice_totals` | Liquidación con desglose de base gravable e IVA incluido (19%, tarifas con IVA). |
