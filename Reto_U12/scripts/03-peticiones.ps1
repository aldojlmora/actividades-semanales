# Paso 3 - Exito, 400, 404, 409, rechazos de seguridad, cache y acceso por propietario.
# Es repetible: cada ejecucion crea matriculas nuevas.
. "$PSScriptRoot\lib.ps1"
Set-Location $script:Raiz
$A = '03-peticiones.txt'
Iniciar-Evidencia $A 'Peticiones HTTP: exito, 400, 404, 409, seguridad, cache y propietario'
if (-not (Verificar-App $A)) { exit 1 }

function Selects {
    # Cuenta las sentencias SQL sobre la tabla alumnos que han aparecido en los logs de la app.
    return @(& docker compose logs app 2>&1 | Select-String -Pattern 'from alumnos').Count
}

$id  = 'R' + (Get-Date -Format 'MMddHHmmss')
$tokDoc = Obtener-Csrf 'docente' 'docente123'
$tokAlu = Obtener-Csrf 'alumno' 'alumno123'
if (-not $tokDoc -or -not $tokAlu) { Write-Host 'No se pudo obtener el token CSRF. Esta la aplicacion en marcha?' -ForegroundColor Red; exit 1 }
Escribir $A ("Token CSRF obtenido para docente y alumno (matricula de esta ejecucion: $id)")
Escribir $A ''

Escribir $A '##### A. RESULTADOS HTTP REQUERIDOS #####'
$cuerpoOk = '{"matricula":"' + $id + '","nombre":"Ada Lovelace","correo":"ada.' + $id.ToLower() + '@u.mx","propietario":"alumno"}'
$r1 = Llamar $A 'A1. EXITO: crear alumno (docente + CSRF)' 'POST' '/api/v1/alumnos' -Usuario 'docente' -Clave 'docente123' -Csrf $tokDoc -Cuerpo $cuerpoOk -Esperado '201'
$id1 = ($r1.Cuerpo | ConvertFrom-Json).id

[void](Llamar $A 'A2. VALIDACION 400: matricula vacia, nombre corto, correo invalido' 'POST' '/api/v1/alumnos' -Usuario 'docente' -Clave 'docente123' -Csrf $tokDoc -Cuerpo '{"matricula":"","nombre":"A","correo":"incorrecto"}' -Esperado '400')
[void](Llamar $A 'A3. AUSENCIA 404: alumno inexistente' 'GET' '/api/v1/alumnos/999999' -Usuario 'docente' -Clave 'docente123' -Esperado '404')
[void](Llamar $A 'A4. CONFLICTO 409: misma matricula otra vez' 'POST' '/api/v1/alumnos' -Usuario 'docente' -Clave 'docente123' -Csrf $tokDoc -Cuerpo $cuerpoOk -Esperado '409')

Escribir $A '##### B. RECHAZOS DE SEGURIDAD (causas distintas) #####'
[void](Llamar $A 'B1. 401 por AUSENCIA DE CREDENCIALES: GET sin Authorization' 'GET' '/api/v1/alumnos' -Esperado '401')
[void](Llamar $A 'B2. 403 por ROL: alumno con token CSRF valido intenta crear' 'POST' '/api/v1/alumnos' -Usuario 'alumno' -Clave 'alumno123' -Csrf $tokAlu -Cuerpo ('{"matricula":"X' + $id + '","nombre":"Intruso","correo":"i@u.mx"}') -Esperado '403')
[void](Llamar $A 'B3. 403 por CSRF: docente (rol correcto) sin token CSRF' 'POST' '/api/v1/alumnos' -Usuario 'docente' -Clave 'docente123' -Cuerpo ('{"matricula":"Y' + $id + '","nombre":"Sin token","correo":"s@u.mx"}') -Esperado '403')
Escribir $A 'Lectura: B2 y B3 devuelven 403, pero por motivos distintos. En B2 el token es valido y falla la autorizacion (ALUMNO no puede escribir).'
Escribir $A 'En B3 el rol es correcto (A1 demuestra que ese mismo docente si puede crear) y falla la proteccion CSRF.'
Escribir $A ''

Escribir $A '##### C. CACHE: se mide cuantas consultas SQL a alumnos llegan a PostgreSQL #####'
$n0 = Selects
[void](Llamar $A 'C1. Primera consulta (fallo de cache: debe ir a PostgreSQL)' 'GET' "/api/v1/alumnos/$id1" -Usuario 'docente' -Clave 'docente123' -Esperado '200')
Start-Sleep -Seconds 1; $n1 = Selects
[void](Llamar $A 'C2. Segunda consulta identica (acierto de cache)' 'GET' "/api/v1/alumnos/$id1" -Usuario 'docente' -Clave 'docente123' -Esperado '200')
Start-Sleep -Seconds 1; $n2 = Selects
$cuerpoPut = '{"nombre":"Ada Byron","correo":"ada.byron.' + $id.ToLower() + '@u.mx"}'
[void](Llamar $A 'C3. Modificar alumno (invalida la cache)' 'PUT' "/api/v1/alumnos/$id1" -Usuario 'docente' -Clave 'docente123' -Csrf $tokDoc -Cuerpo $cuerpoPut -Esperado '200')
Start-Sleep -Seconds 1; $n3 = Selects
$r4 = Llamar $A 'C4. Consulta tras modificar (debe traer datos nuevos desde PostgreSQL)' 'GET' "/api/v1/alumnos/$id1" -Usuario 'docente' -Clave 'docente123' -Esperado '200'
Start-Sleep -Seconds 1; $n4 = Selects
$d1 = $n1 - $n0; $d2 = $n2 - $n1; $d4 = $n4 - $n3
Escribir $A ("SELECT sobre alumnos en logs -> consulta 1: +$d1 | consulta 2: +$d2 | consulta tras PUT: +$d4")
if ($d1 -ge 1 -and $d2 -eq 0 -and $d4 -ge 1) { Escribir $A 'CACHE OK: la 2a consulta no toco la base; tras el PUT hubo nueva consulta.' } else { Escribir $A 'REVISAR: los contadores no coinciden con lo esperado (+>=1, +0, +>=1).' }
Escribir $A ('Cuerpo de C4 (debe mostrar el nombre nuevo): ' + $r4.Cuerpo)
Escribir $A ''

Escribir $A '##### D. ACCESO POR PROPIETARIO #####'
$idB = 'R' + (Get-Date -Format 'MMddHHmmss') + 'B'
$r5 = Llamar $A 'D0. Crear alumno de OTRA persona (propietario otra-persona)' 'POST' '/api/v1/alumnos' -Usuario 'docente' -Clave 'docente123' -Csrf $tokDoc -Cuerpo ('{"matricula":"' + $idB + '","nombre":"Emmy Noether","correo":"emmy.' + $idB.ToLower() + '@u.mx","propietario":"otra-persona"}') -Esperado '201'
$id2 = ($r5.Cuerpo | ConvertFrom-Json).id
[void](Llamar $A 'D1. El alumno consulta SU registro' 'GET' "/api/v1/alumnos/$id1" -Usuario 'alumno' -Clave 'alumno123' -Esperado '200')
[void](Llamar $A 'D2. El alumno consulta el registro de OTRA persona (404, no revela que existe)' 'GET' "/api/v1/alumnos/$id2" -Usuario 'alumno' -Clave 'alumno123' -Esperado '404')
[void](Llamar $A 'D3. El docente consulta el registro de otra persona' 'GET' "/api/v1/alumnos/$id2" -Usuario 'docente' -Clave 'docente123' -Esperado '200')
$rl = Llamar $A 'D4. El alumno lista alumnos (solo debe ver los suyos)' 'GET' '/api/v1/alumnos' -Usuario 'alumno' -Clave 'alumno123' -Esperado '200'
$lista = $rl.Cuerpo | ConvertFrom-Json
$ajenos = @($lista | Where-Object { $_.propietario -ne 'alumno' }).Count
$propios = @($lista | Where-Object { $_.propietario -eq 'alumno' }).Count
Escribir $A "Lista del alumno: $propios registro(s) propio(s) y $ajenos ajeno(s) (esperado: ajenos = 0)"
$rd = Llamar $A 'D5. El docente lista alumnos (ve todos)' 'GET' '/api/v1/alumnos' -Usuario 'docente' -Clave 'docente123' -Esperado '200'
$todos = $rd.Cuerpo | ConvertFrom-Json
$visibles = @($todos | ForEach-Object { $_ }).Count
Escribir $A "Registros visibles para el docente: $visibles (incluye propios y ajenos)"
Escribir $A ''
Resumen $A
