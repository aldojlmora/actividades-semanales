# Paso 5 - Cierre ordenado. Conserva el volumen con los datos salvo que se use -LimpiarTodo.
param([switch]$LimpiarTodo)
. "$PSScriptRoot\lib.ps1"
Set-Location $script:Raiz
$A = '05-cierre.txt'
Iniciar-Evidencia $A 'Cierre de los servicios'
[void](Ejecutar-Y-Registrar $A 'docker' @('compose', 'ps'))
if ($LimpiarTodo) {
    Escribir $A 'Modo -LimpiarTodo: se elimina tambien el volumen (los datos se pierden).'
    [void](Ejecutar-Y-Registrar $A 'docker' @('compose', 'down', '-v'))
} else {
    [void](Ejecutar-Y-Registrar $A 'docker' @('compose', 'down'))
}
[void](Ejecutar-Y-Registrar $A 'docker' @('compose', 'ps', '-a'))
[void](Ejecutar-Y-Registrar $A 'docker' @('volume', 'ls', '--filter', 'name=datos_academicos'))
if ($LimpiarTodo) { Escribir $A 'Resultado esperado: la lista de volumenes esta vacia.' }
else { Escribir $A 'Resultado esperado: el volumen datos_academicos sigue en la lista (datos conservados).' }
