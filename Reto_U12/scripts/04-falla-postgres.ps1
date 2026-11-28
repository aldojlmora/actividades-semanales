# Paso 4 - Falla controlada de PostgreSQL y efecto sobre readiness.
. "$PSScriptRoot\lib.ps1"
Set-Location $script:Raiz
$A = '04-falla-postgres.txt'
Iniciar-Evidencia $A 'Falla controlada de PostgreSQL: readiness, liveness y peticiones'
if (-not (Verificar-App $A)) { exit 1 }
$id = 'F' + (Get-Date -Format 'MMddHHmmss')
$tok = Obtener-Csrf 'docente' 'docente123'
if (-not $tok) { Write-Host 'No se pudo obtener el token CSRF. Esta la aplicacion en marcha?' -ForegroundColor Red; exit 1 }

Escribir $A '##### 1. PREPARACION (base disponible) #####'
$ra = Llamar $A 'Crear alumno A' 'POST' '/api/v1/alumnos' -Usuario 'docente' -Clave 'docente123' -Csrf $tok -Cuerpo ('{"matricula":"' + $id + 'A","nombre":"Alumno A","correo":"a.' + $id.ToLower() + '@u.mx"}') -Esperado '201'
$rb = Llamar $A 'Crear alumno B' 'POST' '/api/v1/alumnos' -Usuario 'docente' -Clave 'docente123' -Csrf $tok -Cuerpo ('{"matricula":"' + $id + 'B","nombre":"Alumno B","correo":"b.' + $id.ToLower() + '@u.mx"}') -Esperado '201'
$idA = ($ra.Cuerpo | ConvertFrom-Json).id
$idB = ($rb.Cuerpo | ConvertFrom-Json).id
[void](Llamar $A 'Consultar A (queda en cache)' 'GET' "/api/v1/alumnos/$idA" -Usuario 'docente' -Clave 'docente123' -Esperado '200')
[void](Llamar $A 'ANTES - Readiness' 'GET' '/actuator/health/readiness' -Esperado '200')
[void](Llamar $A 'ANTES - Liveness' 'GET' '/actuator/health/liveness' -Esperado '200')

Escribir $A '##### 2. FALLA: se detiene PostgreSQL #####'
[void](Ejecutar-Y-Registrar $A 'docker' @('compose', 'stop', 'postgres'))
$segCaida = Esperar-Readiness -Codigo 503 -MaxSeg 90
Escribir $A "Readiness paso a HTTP 503 tras $segCaida s (-1 = no cambio)"
Escribir $A ''
[void](Llamar $A 'DURANTE - Readiness' 'GET' '/actuator/health/readiness' -Esperado '503')
[void](Llamar $A 'DURANTE - Liveness (la app sigue viva)' 'GET' '/actuator/health/liveness' -Esperado '200')
[void](Llamar $A 'DURANTE - Salud global como ADMIN (muestra el componente db)' 'GET' '/actuator/health' -Usuario 'admin' -Clave 'admin123' -Esperado '503')
[void](Llamar $A 'DURANTE - Consultar A (ya estaba en cache)' 'GET' "/api/v1/alumnos/$idA" -Usuario 'docente' -Clave 'docente123' -Esperado '200|500' -MaxSeg 40)
[void](Llamar $A 'DURANTE - Consultar B (nunca consultado: necesita la base)' 'GET' "/api/v1/alumnos/$idB" -Usuario 'docente' -Clave 'docente123' -Esperado '500' -MaxSeg 40)
Escribir $A '--- Lineas relevantes de los logs de la aplicacion ---'
(& docker compose logs app --tail 200 2>&1) | Select-String -Pattern 'Falla no prevista|HikariPool|Connection refused|could not|PSQLException' |
    Select-Object -Last 6 | ForEach-Object { Escribir $A $_.Line }
Escribir $A ''

Escribir $A '##### 3. RECUPERACION: se inicia PostgreSQL de nuevo #####'
[void](Ejecutar-Y-Registrar $A 'docker' @('compose', 'start', 'postgres'))
$segRec = Esperar-Readiness -Codigo 200 -MaxSeg 150
Escribir $A "Readiness volvio a HTTP 200 tras $segRec s (-1 = no se recupero)"
Escribir $A ''
[void](Llamar $A 'DESPUES - Readiness' 'GET' '/actuator/health/readiness' -Esperado '200')
[void](Llamar $A 'DESPUES - Consultar B (ahora si responde)' 'GET' "/api/v1/alumnos/$idB" -Usuario 'docente' -Clave 'docente123' -Esperado '200')
[void](Ejecutar-Y-Registrar $A 'docker' @('compose', 'ps'))
Resumen $A
