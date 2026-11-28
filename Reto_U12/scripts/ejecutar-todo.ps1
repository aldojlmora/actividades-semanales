# Ejecuta el reto completo en orden. Uso:
#   .\scripts\ejecutar-todo.ps1 -Jdk21Home "C:\Program Files\Java\jdk-21"
# Con -Jdk21Home se prueba primero la compatibilidad con Java 21; despues se construye con JDK 25
# (el JDK 25 debe ser el predeterminado de la sesion: java -version).
param([string]$Jdk21Home = '')
$aqui = $PSScriptRoot
if ($Jdk21Home) {
    & "$aqui\01-construir.ps1" -JdkHome $Jdk21Home -Etiqueta java21
    if ($LASTEXITCODE -ne 0) { Write-Host 'Fallo la construccion con Java 21' -ForegroundColor Red; exit 1 }
}
& "$aqui\01-construir.ps1"
if ($LASTEXITCODE -ne 0) { Write-Host 'Fallo la construccion con JDK 25' -ForegroundColor Red; exit 1 }
& "$aqui\02-iniciar.ps1"
if ($LASTEXITCODE -ne 0) { exit 1 }
& "$aqui\03-peticiones.ps1"
& "$aqui\04-falla-postgres.ps1"
& "$aqui\05-cierre.ps1"
Write-Host 'Listo. Revisa la carpeta evidencia\' -ForegroundColor Green
