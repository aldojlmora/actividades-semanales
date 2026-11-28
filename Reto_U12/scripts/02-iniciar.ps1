# Paso 2 - Inicio con Docker Compose y comprobaciones de salud y metricas.
. "$PSScriptRoot\lib.ps1"
Set-Location $script:Raiz
$A = '02-inicio.txt'
Iniciar-Evidencia $A 'Inicio de PostgreSQL y de la aplicacion con Docker Compose'

if (-not (Test-Path 'target\backend-academico-0.0.12-SNAPSHOT.jar')) {
    Write-Host 'No existe el JAR. Ejecuta primero .\scripts\01-construir.ps1' -ForegroundColor Red
    exit 1
}
[void](Ejecutar-Y-Registrar $A 'docker' @('compose', 'version'))
if (-not (Verificar-Puerto $A)) { exit 1 }
$codigoUp = Ejecutar-Y-Registrar $A 'docker' @('compose', 'up', '-d', '--build')
if ($codigoUp -ne 0 -or -not (Verificar-App $A)) {
    Escribir $A 'ERROR: docker compose up no dejo la aplicacion en ejecucion. Revisa el mensaje anterior.'
    exit 1
}
$seg = Esperar-Readiness -Codigo 200 -MaxSeg 180
Escribir $A "Readiness llego a HTTP 200 en $seg s (-1 = no llego)"
Escribir $A ''
[void](Ejecutar-Y-Registrar $A 'docker' @('compose', 'ps'))

[void](Llamar $A 'Salud publica (sin detalles)'            'GET' '/actuator/health' -Esperado '200')
[void](Llamar $A 'Liveness'                                'GET' '/actuator/health/liveness' -Esperado '200')
[void](Llamar $A 'Readiness (incluye PostgreSQL)'          'GET' '/actuator/health/readiness' -Esperado '200')
[void](Llamar $A 'Metricas SIN credenciales'               'GET' '/actuator/metrics' -Esperado '401')
[void](Llamar $A 'Metricas con rol ALUMNO (rol insuficiente)' 'GET' '/actuator/metrics' -Usuario 'alumno' -Clave 'alumno123' -Esperado '403')
[void](Llamar $A 'Metricas con rol ADMIN'                  'GET' '/actuator/metrics' -Usuario 'admin' -Clave 'admin123' -Esperado '200')
Resumen $A
