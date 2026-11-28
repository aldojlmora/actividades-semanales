# Reto final U12 - Backend académico entregable desde una carpeta limpia

Spring Boot 4.1 · Java 21 (bytecode) compilado con JDK 25 · PostgreSQL 17 · Docker Compose.
Toda la evidencia se puede repetir desde **PowerShell**, sin IDE ni Postman.

## 1. Requisitos
| Herramienta | Versión | Comprobación |
|---|---|---|
| JDK 25 (para construir) | 25 | `java -version` → 25 |
| JDK 21 (prueba de compatibilidad) | 21 | ruta, p. ej. `C:\Program Files\Java\jdk-21` |
| Docker Desktop (en ejecución) | reciente | `docker compose version` |
| PowerShell | 5.1 o 7+ | `curl.exe --version` |
| Puerto 8080 libre | API de la aplicación | **Detén antes cualquier otro stack** (p. ej. `docker compose down` en la carpeta de la práctica anterior) |

Maven no se instala: se usa el wrapper (`mvnw.cmd`), que descarga Maven 3.9.11.
Las pruebas de integración usan Testcontainers, por eso **Docker debe estar iniciado** al probar.

Si PowerShell bloquea los scripts: `Set-ExecutionPolicy -Scope Process Bypass`.

## 2. Carpeta limpia
Esta carpeta no incluye `target/`, `.idea/` ni datos. Todo se genera con los scripts.

```
Reto_U12/
  README.md  pom.xml  Dockerfile  compose.yaml  requests.http  mvnw  mvnw.cmd  .mvn/
  src/                       (código, migraciones V1-V3, pruebas)
  scripts/                   (01 a 05 + ejecutar-todo.ps1 + lib.ps1)
  evidencia/                 (se llena al ejecutar los scripts)
```

## 3. Ejecución completa (un solo comando)
```powershell
cd Reto_U12
.\scripts\ejecutar-todo.ps1 -Jdk21Home "C:\Program Files\Java\jdk-21"
```
O paso a paso:

| Paso | Comando | Qué demuestra | Evidencia |
|---|---|---|---|
| 1a | `.\scripts\01-construir.ps1 -JdkHome "C:\Program Files\Java\jdk-21" -Etiqueta java21` | Compila y pasa pruebas con Java 21 | `01-construccion-java21.txt` |
| 1b | `.\scripts\01-construir.ps1` | Construye con JDK 25; bytecode `major version 65` (= Java 21) | `01-construccion-jdk25.txt` |
| 2 | `.\scripts\02-iniciar.ps1` | `docker compose up -d --build`, salud, liveness, readiness, métricas (401/403/200) | `02-inicio.txt` |
| 3 | `.\scripts\03-peticiones.ps1` | Éxito 201, 400, 404, 409, 401, 403 por rol, 403 por CSRF, caché, propietario | `03-peticiones.txt` |
| 4 | `.\scripts\04-falla-postgres.ps1` | Se detiene PostgreSQL, se observa readiness y se recupera | `04-falla-postgres.txt` |
| 5 | `.\scripts\05-cierre.ps1` | `docker compose down` conservando el volumen | `05-cierre.txt` |

Ejecuta 1a antes que 1b para que el JAR que copia Docker sea el construido con JDK 25.
Cada script termina con un RESUMEN `OK/FALLA` por caso. Para empezar de cero: `.\scripts\05-cierre.ps1 -LimpiarTodo`.

## 4. Peticiones manuales equivalentes (curl.exe)
```powershell
# Sesión y token CSRF del docente
curl.exe -s -c docente.cookies -u docente:docente123 http://localhost:8080/api/v1/csrf
# Crear (sustituye TOKEN por el valor devuelto)
curl.exe -i -b docente.cookies -u docente:docente123 -H "X-CSRF-TOKEN: TOKEN" -H "Content-Type: application/json" `
  --data-binary '{\"matricula\":\"A001\",\"nombre\":\"Ada Lovelace\",\"correo\":\"ada@u.mx\",\"propietario\":\"alumno\"}' `
  http://localhost:8080/api/v1/alumnos
```
Las cuentas de laboratorio son `alumno/alumno123`, `docente/docente123` y `admin/admin123`.

## 5. Resultados esperados
| Caso | Esperado | Causa |
|---|---|---|
| Éxito | 201 + `Location` | Docente con rol y token CSRF válidos |
| Validación | 400 `DATOS_INVALIDOS` con lista `campos` | Bean Validation en el DTO |
| Ausencia | 404 `ALUMNO_NO_ENCONTRADO` | Id inexistente |
| Conflicto | 409 `MATRICULA_DUPLICADA` | Matrícula única |
| Seguridad 1 | 401 | Sin credenciales |
| Seguridad 2 | 403 | Rol ALUMNO no puede escribir (token CSRF válido) |
| Seguridad 3 | 403 | Docente sin token CSRF (rol correcto) |

## 6. Falla controlada de PostgreSQL y readiness
`docker compose stop postgres` y después `docker compose start postgres`.

* **Readiness** (`/actuator/health/readiness`) incluye `readinessState` y `db`
  (`management.endpoint.health.group.readiness.include=readinessState,db`). Sin PostgreSQL pasa a **503**:
  la aplicación está viva pero no puede atender tráfico, y un balanceador dejaría de enviarle peticiones.
* **Liveness** no depende de la base y se mantiene en **200**: reiniciar la aplicación no arregla una base caída,
  así que no debe provocar un reinicio en bucle.
* Las peticiones que necesitan la base fallan con 500 `ERROR_INTERNO` (sin detalles internos) tras
  `spring.datasource.hikari.connection-timeout=5000` (5 s en lugar de 30 s). Una lectura ya cacheada puede
  seguir respondiendo 200; el script registra lo que ocurra realmente.
* Al reiniciar PostgreSQL el pool de conexiones se recupera solo y readiness vuelve a 200 sin reiniciar la app.
* `depends_on: service_healthy` sólo protege el **arranque**; no vigila la base durante la ejecución.

## 7. Decisión sobre la caché
**Se conserva** la caché `alumnos` (consulta por id) y **se retira** `alumnosLista`.

* A favor de conservar por id: el objeto es pequeño, está acotado por los ids consultados y toda escritura
  invalida la caché completa (`allEntries = true`), de modo que no se sirven datos viejos en esta única réplica.
  `TransactionAwareCacheManagerProxy` difiere la invalidación al commit y evita repoblar con datos de una
  transacción que luego se revierte. La prueba es el contador de SQL en `03-peticiones.txt` (sección C) y, durante la caída de PostgreSQL, que un alumno ya consultado sigue respondiendo 200 mientras uno no consultado falla con 500 (`04-falla-postgres.txt`).
* En contra de la lista: no tiene límite (crece con la tabla), se vacía en cada escritura (aciertos casi nulos)
  y hace que cada acierto copie toda la tabla en memoria.
* Límites aceptados y su salida: no hay TTL ni coordinación entre réplicas. Con más de una instancia habría
  lecturas obsoletas; la solución sería Caffeine con `expireAfterWrite` corto (instancia única) o Redis
  (varias instancias).
* La autorización **no** se apoya en la caché: se evalúa en el controlador después de leer el valor,
  de modo que un valor cacheado por un usuario nunca se entrega a otro sin comprobar la propiedad.

## 8. Mejora: acceso por propietario
* Migración `V3__propietario_alumnos.sql`: columna `propietario` (nombre de usuario) con índice.
* `POST /api/v1/alumnos` acepta `propietario` opcional; `PUT` lo conserva.
* Usuario con rol ALUMNO (sin DOCENTE ni ADMIN): `GET /{id}` sobre un registro ajeno o sin dueño devuelve
  **404** (no revela su existencia) y `GET /` devuelve sólo sus registros. DOCENTE y ADMIN ven todo.
* Pruebas: `SeguridadTest` (6 casos nuevos) y `AlumnoTest` (2 casos nuevos).
* Los registros creados antes de V3 quedan sin propietario y sólo los ve DOCENTE/ADMIN.

## 9. Solución de problemas
| Síntoma | Causa y arreglo |
|---|---|
| `docker compose build` no encuentra el JAR | Falta `01-construir.ps1` |
| Pruebas fallan con "Could not find a valid Docker environment" | Docker Desktop apagado |
| Puerto 8080 ocupado (`port is already allocated`) | Otro stack lo usa: `docker compose down` en esa carpeta. Los scripts 02-04 ahora **abortan** en vez de consultar a la app equivocada |
| `curl` muestra HTML o error en PowerShell | Usa `curl.exe`, no el alias `curl` |
| 403 inesperado en POST | Token CSRF caducado: repite `Obtener-Csrf` (los scripts lo hacen solos) |
| Readiness no baja a 503 | Espera unos segundos; el script sondea hasta 90 s |
