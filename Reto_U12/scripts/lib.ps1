# lib.ps1 - funciones comunes de los scripts del reto U12.
# Requiere Windows PowerShell 5.1 o PowerShell 7+, curl.exe (incluido en Windows 10/11) y Docker.
$ErrorActionPreference = 'Continue'
$script:Base  = 'http://localhost:8080'
$script:Raiz  = Split-Path -Parent $PSScriptRoot
$script:EvDir = Join-Path $script:Raiz 'evidencia'
$script:Tmp   = Join-Path ([IO.Path]::GetTempPath()) 'reto-u12'
$script:Utf8  = New-Object System.Text.UTF8Encoding($false)
$script:Resultados = New-Object System.Collections.ArrayList
New-Item -ItemType Directory -Force -Path $script:EvDir | Out-Null
New-Item -ItemType Directory -Force -Path $script:Tmp | Out-Null

function Escribir {
    # Muestra el texto en pantalla y lo agrega al archivo de evidencia.
    param([string]$Archivo, [string]$Texto)
    Write-Host $Texto
    [IO.File]::AppendAllText((Join-Path $script:EvDir $Archivo), $Texto + [Environment]::NewLine, $script:Utf8)
}

function Iniciar-Evidencia {
    param([string]$Archivo, [string]$Titulo)
    $ruta = Join-Path $script:EvDir $Archivo
    if (Test-Path $ruta) { Remove-Item $ruta -Force }
    $script:Resultados.Clear()
    Escribir $Archivo ('# ' + $Titulo)
    Escribir $Archivo ('# Fecha: ' + (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'))
    Escribir $Archivo ''
}

function Obtener-Csrf {
    # Inicia sesion con HTTP Basic, conserva la cookie de sesion y devuelve el token CSRF.
    param([string]$Usuario, [string]$Clave)
    $jar = Join-Path $script:Tmp ($Usuario + '.cookies')
    if (Test-Path $jar) { Remove-Item $jar -Force }
    $json = & curl.exe -s -m 20 -c $jar -u ($Usuario + ':' + $Clave) ($script:Base + '/api/v1/csrf')
    $obj = ($json -join '') | ConvertFrom-Json
    return $obj.token
}

function Llamar {
    # Ejecuta una peticion con curl.exe, la registra y devuelve Codigo, Cuerpo y Segundos.
    param(
        [string]$Archivo, [string]$Titulo, [string]$Metodo, [string]$Ruta,
        [string]$Usuario = '', [string]$Clave = '', [string]$Cuerpo = '',
        [string]$Csrf = '', [string]$Esperado = '200', [int]$MaxSeg = 30
    )
    $cab = Join-Path $script:Tmp 'cabeceras.txt'
    $res = Join-Path $script:Tmp 'respuesta.txt'
    foreach ($f in @($cab, $res)) { if (Test-Path $f) { Remove-Item $f -Force } }

    $p = @('-s', '-m', "$MaxSeg", '-X', $Metodo, '-D', $cab, '-o', $res, '-w', '%{http_code}')
    $detalle = ''
    if ($Usuario) {
        $p += @('-u', ($Usuario + ':' + $Clave))
        $detalle = " (usuario $Usuario"
    }
    if ($Csrf) {
        $jar = Join-Path $script:Tmp ($Usuario + '.cookies')
        $p += @('-b', $jar, '-c', $jar, '-H', ('X-CSRF-TOKEN: ' + $Csrf))
        $detalle += ', con cookie de sesion y X-CSRF-TOKEN'
    } elseif ($Usuario) {
        $detalle += ', SIN cookie de sesion ni X-CSRF-TOKEN'
    }
    if ($detalle) { $detalle += ')' }
    if ($Cuerpo) {
        $archivoCuerpo = Join-Path $script:Tmp 'cuerpo.json'
        [IO.File]::WriteAllText($archivoCuerpo, $Cuerpo, $script:Utf8)
        $p += @('-H', 'Content-Type: application/json', '--data-binary', ('@' + $archivoCuerpo))
    }
    $p += ($script:Base + $Ruta)

    $sw = [Diagnostics.Stopwatch]::StartNew()
    $codigo = (& curl.exe @p) -join ''
    $sw.Stop()
    if (-not $codigo) { $codigo = '000' }

    $texto = ''
    if (Test-Path $res) { $texto = [IO.File]::ReadAllText($res, [Text.Encoding]::UTF8).Trim() }
    $estado = 'FALLA'
    if ($codigo -match ('^(' + $Esperado + ')$')) { $estado = 'OK' }

    Escribir $Archivo ('=== ' + $Titulo)
    Escribir $Archivo ('> ' + $Metodo + ' ' + $Ruta + $detalle)
    if ($Cuerpo) { Escribir $Archivo ('> cuerpo: ' + $Cuerpo) }
    Escribir $Archivo ('< HTTP ' + $codigo + '   esperado: ' + $Esperado + '   => ' + $estado + '   (' + [math]::Round($sw.Elapsed.TotalSeconds, 2) + ' s)')
    if (Test-Path $cab) {
        Get-Content $cab | Where-Object { $_ -match '^(Location|WWW-Authenticate|Content-Type):' } |
            ForEach-Object { Escribir $Archivo ('< ' + $_) }
    }
    if ($texto.Length -gt 1500) { $texto = $texto.Substring(0, 1500) + ' ...[recortado]' }
    if ($texto) { Escribir $Archivo ('< ' + $texto) }
    Escribir $Archivo ''

    [void]$script:Resultados.Add([pscustomobject]@{ Titulo = $Titulo; Codigo = $codigo; Esperado = $Esperado; Estado = $estado })
    return [pscustomobject]@{ Codigo = [int]$codigo; Cuerpo = $texto; Segundos = $sw.Elapsed.TotalSeconds }
}

function Esperar-Readiness {
    # Sondea /actuator/health/readiness hasta recibir el codigo indicado. Devuelve los segundos o -1.
    param([int]$Codigo = 200, [int]$MaxSeg = 120)
    $t0 = Get-Date
    while (((Get-Date) - $t0).TotalSeconds -lt $MaxSeg) {
        $c = (& curl.exe -s -m 5 -o NUL -w '%{http_code}' ($script:Base + '/actuator/health/readiness')) -join ''
        if ($c -match '^\d+$' -and [int]$c -eq $Codigo) { return [math]::Round(((Get-Date) - $t0).TotalSeconds, 1) }
        Start-Sleep -Seconds 2
    }
    return -1
}

function Ejecutar-Y-Registrar {
    # Ejecuta un comando nativo, muestra su salida y la guarda en la evidencia.
    param([string]$Archivo, [string]$Comando, [string[]]$Argumentos)
    Escribir $Archivo ('$ ' + $Comando + ' ' + ($Argumentos -join ' '))
    $salida = & $Comando @Argumentos 2>&1 | ForEach-Object { '' + $_ }
    foreach ($linea in $salida) { Escribir $Archivo $linea }
    Escribir $Archivo ''
    return $LASTEXITCODE
}

function Resumen {
    param([string]$Archivo)
    Escribir $Archivo '## RESUMEN'
    $ok = 0
    foreach ($r in $script:Resultados) {
        if ($r.Estado -eq 'OK') { $ok++ }
        Escribir $Archivo ('{0,-5} HTTP {1,-4} esperado {2,-8} {3}' -f $r.Estado, $r.Codigo, $r.Esperado, $r.Titulo)
    }
    Escribir $Archivo ("Casos con el codigo esperado: $ok de " + $script:Resultados.Count)
}

function Verificar-Puerto {
    # Aborta si OTRO programa (por ejemplo el stack de una practica anterior) ocupa el puerto 8080.
    param([string]$Archivo)
    $propio = (& docker compose ps --status running -q app 2>$null) -join ''
    if ($propio) { return $true }
    $ocupado = Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue
    if (-not $ocupado) { return $true }
    $quien = (& docker ps --filter 'publish=8080' --format '{{.Names}} ({{.Image}})' 2>&1) -join '; '
    Escribir $Archivo 'ERROR: el puerto 8080 ya esta ocupado por otro programa o contenedor.'
    Escribir $Archivo ('Contenedores que lo publican: ' + $quien)
    Escribir $Archivo 'Solucion: en la carpeta de la otra practica ejecuta  docker compose down  (o cierra el proceso) y repite.'
    Escribir $Archivo 'Sin esto, las respuestas vendrian de otro programa y la evidencia seria invalida.'
    return $false
}

function Verificar-App {
    # Confirma que el contenedor app de ESTE proyecto esta en ejecucion antes de hacer peticiones.
    param([string]$Archivo)
    $id = (& docker compose ps --status running -q app 2>$null) -join ''
    if (-not $id) {
        Escribir $Archivo 'ERROR: el contenedor app de este proyecto NO esta en ejecucion.'
        Escribir $Archivo 'Las respuestas de localhost:8080 vendrian de otro programa. Ejecuta primero 02-iniciar.ps1.'
        return $false
    }
    return $true
}
