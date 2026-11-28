# Paso 1 - Construccion y pruebas.
#   JDK 25 (predeterminado):  .\scripts\01-construir.ps1
#   Java 21 (compatibilidad): .\scripts\01-construir.ps1 -JdkHome "C:\Program Files\Java\jdk-21" -Etiqueta java21
# Ejecuta primero la variante Java 21 y al final la de JDK 25, para que el JAR que usa Docker sea el de JDK 25.
param([string]$JdkHome = '', [string]$Etiqueta = 'jdk25')
. "$PSScriptRoot\lib.ps1"
Set-Location $script:Raiz
$javaHomeOriginal = $env:JAVA_HOME
$pathOriginal = $env:PATH
if ($JdkHome) {
    $env:JAVA_HOME = $JdkHome
    $env:PATH = "$JdkHome\bin;$env:PATH"
}
$A = "01-construccion-$Etiqueta.txt"
Iniciar-Evidencia $A "Construccion y pruebas ($Etiqueta)"

[void](Ejecutar-Y-Registrar $A 'java' @('-version'))
[void](Ejecutar-Y-Registrar $A '.\mvnw.cmd' @('-v'))

Escribir $A '$ .\mvnw.cmd clean test package'
$log = Join-Path $script:EvDir "01-maven-$Etiqueta.log"
$salida = & .\mvnw.cmd clean test package 2>&1 | ForEach-Object { Write-Host $_; '' + $_ }
$codigoMvn = $LASTEXITCODE
$salida | Set-Content -Path $log -Encoding UTF8
$salida | Select-String -Pattern 'Tests run:|BUILD |Running |Total time' | ForEach-Object { Escribir $A $_.Line }
Escribir $A ("Codigo de salida de Maven: $codigoMvn  (0 = correcto)")
Escribir $A "Registro completo: evidencia\01-maven-$Etiqueta.log"
Escribir $A ''

Escribir $A '$ javap -v -cp target\classes mx.edu.backendacademico.BackendAcademicoApplication | findstr major'
$m = & javap -v -cp target\classes mx.edu.backendacademico.BackendAcademicoApplication 2>&1 | Select-String 'major version'
Escribir $A ('' + $m)
Escribir $A '(major version 65 = bytecode de Java 21, porque el pom fija maven.compiler.release=21)'
Escribir $A ''
Get-ChildItem target\*.jar -ErrorAction SilentlyContinue | ForEach-Object { Escribir $A ('JAR: ' + $_.Name + '  ' + $_.Length + ' bytes') }
# Restaura el entorno de esta sesion.
$env:JAVA_HOME = $javaHomeOriginal
$env:PATH = $pathOriginal
exit $codigoMvn
