# Datos de ejemplo para la exposición. Con la aplicación arrancada:  .\scripts\datos-demo.ps1
# Se puede repetir: solo crea lo que falta. Las citas son del día en que se ejecuta.
param([string]$Base = 'http://localhost:8080/api')
$ErrorActionPreference = 'Stop'
# Usuario de prueba local, el mismo que siembra DataInitializer.
$h = @{ Authorization = 'Basic ' + [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes('admin:admin1234')) }

function Get-Api($ruta) {
    $r = Invoke-WebRequest "$Base/$ruta" -Headers $h -UseBasicParsing
    [Text.Encoding]::UTF8.GetString($r.RawContentStream.ToArray()) | ConvertFrom-Json | ForEach-Object { $_ }
}
function Send-Api($ruta, $cuerpo) {
    $bytes = [Text.Encoding]::UTF8.GetBytes(($cuerpo | ConvertTo-Json))
    Invoke-RestMethod "$Base/$ruta" -Method Post -Headers $h -ContentType 'application/json; charset=utf-8' -Body $bytes
}
function Get-Paciente($nombre) {
    $p = (Get-Api "clinica/pacientes?nombre=$nombre").content | Where-Object nombre -eq $nombre | Select-Object -First 1
    if (-not $p) { Write-Warning "No encuentro al paciente $nombre" }
    $p
}
function Add-Cita($nombre, [datetime]$cuando, $titulo, $estado) {
    $p = Get-Paciente $nombre
    if (-not $p) { return }
    $dia = $cuando.ToString('yyyy-MM-dd')
    $ya = Get-Api "clinica/agenda/paciente/$($p.id)" |
        Where-Object { $_.title -eq $titulo -and "$($_.startsAt)".StartsWith($dia) -and ($_.status -eq $estado -or $titulo -ne 'Revisión') }
    if ($ya) { "  ya estaba: cita de $nombre"; return }
    Send-Api 'clinica/agenda' @{ patientId = $p.id; title = $titulo; status = $estado
        startsAt = $cuando.ToString('yyyy-MM-ddTHH:mm:00'); endsAt = $cuando.AddMinutes(20).ToString('yyyy-MM-ddTHH:mm:00') } | Out-Null
    "  creada: cita de $nombre ($($cuando.ToString('dd/MM HH:mm')))"
}

$ahora = Get-Date
'Clínica'
Add-Cita 'Bigotes' $ahora.AddHours(-1) 'Control de peso' 'COMPLETED'
Add-Cita 'Canela' $ahora.AddMinutes(5) 'Revisión' 'SCHEDULED'
Add-Cita 'Rocky' $ahora.Date.AddDays(1).AddHours(10) 'Vacunación' 'SCHEDULED'

$nube = Get-Paciente 'Nube'
if ($nube) {
    if ((Get-Api "clinica/avisos?pacienteId=$($nube.id)&size=100").content | Where-Object titulo -eq 'Vacuna anual') { '  ya estaba: aviso de Nube' }
    else {
        Send-Api 'clinica/avisos' @{ pacienteId = $nube.id; categoria = 'VACUNACION'; titulo = 'Vacuna anual'; fechaObjetivo = $ahora.ToString('yyyy-MM-dd') } | Out-Null
        '  creado: aviso de Nube'
    }
}

if (Get-Api 'clinica/medications' | Where-Object name -eq 'Meloxicam 1,5 mg/ml') { '  ya estaba: Meloxicam' }
else {
    $m = Send-Api 'clinica/medications' @{ name = 'Meloxicam 1,5 mg/ml' }
    $id = if ($m.medication) { $m.medication.id } else { $m.id }
    Send-Api "clinica/medications/$id/receipts" @{ qty = 20 } | Out-Null
    '  creado: Meloxicam con 20 en stock'
}

'Ganadería'
$amox = Get-Api 'inventario/medicamentos' | Where-Object nombreComercial -eq 'Amoxicilina 15% (demo)' | Select-Object -First 1
if ($amox) { '  ya estaba: Amoxicilina' }
else {
    $amox = Send-Api 'inventario/medicamentos' @{ nombreComercial = 'Amoxicilina 15% (demo)'; principioActivo = 'Amoxicilina'
        especieDestino = 'VACUNO'; categoriaPran = 'C'; diasRetiradaDefecto = 5; stockMinimoAlerta = 10 }
    Send-Api 'inventario/entradas' @{ medicamentoId = $amox.id; numeroLote = 'DEMO-AMX-1'
        fechaCaducidad = $ahora.AddYears(1).ToString('yyyy-MM-dd'); cantidad = 500 } | Out-Null
    '  creada: Amoxicilina con 500 en stock (5 días de retirada)'
}
foreach ($med in @(
        @{ n = 'Vacuna Newcastle (demo)'; p = 'Virus Newcastle atenuado'; e = 'AVICOLA'; r = 0; q = 3000; l = 'DEMO-NWC-1' },
        @{ n = 'Amprolio 20% (demo)'; p = 'Amprolio'; e = 'AVICOLA'; r = 3; q = 40; l = 'DEMO-AMP-1' },
        @{ n = 'Meloxicam 20 mg/ml (demo)'; p = 'Meloxicam'; e = 'VACUNO'; r = 5; q = 60; l = 'DEMO-MLX-1' })) {
    if (Get-Api 'inventario/medicamentos' | Where-Object nombreComercial -eq $med.n) { "  ya estaba: $($med.n)"; continue }
    $nuevo = Send-Api 'inventario/medicamentos' @{ nombreComercial = $med.n; principioActivo = $med.p
        especieDestino = $med.e; categoriaPran = 'C'; diasRetiradaDefecto = $med.r; stockMinimoAlerta = 10 }
    Send-Api 'inventario/entradas' @{ medicamentoId = $nuevo.id; numeroLote = $med.l
        fechaCaducidad = $ahora.AddYears(1).ToString('yyyy-MM-dd'); cantidad = $med.q } | Out-Null
    "  creado: $($med.n) con $($med.q) en stock"
}

try {
    $granja = (Get-Api 'ganaderia/explotaciones/resumen?size=100').content | Where-Object name -eq 'Granja Avícola El Corral'
    if (-not $granja) {
        $granja = Send-Api 'ganaderia/explotaciones' @{ name = 'Granja Avícola El Corral'; regaCode = 'ES1500300003'
            mainSpecies = 'AVICOLA'; municipality = 'Lalín'; managerName = 'Rosa Vilar'; veterinarianAssignedPhone = '+34600555666' }
    }
    if ($granja.totalHeads -gt 0) { '  ya estaba: Granja Avícola El Corral' }
    else {
        foreach ($lote in @(
                @{ c = 'GALL-NAVE-1'; s = 'Ponedoras'; u = 'Nave 1'; n = 1200 },
                @{ c = 'GALL-NAVE-2'; s = 'Ponedoras'; u = 'Nave 2'; n = 900 },
                @{ c = 'GALL-RECRIA'; s = 'Pollitas de recría'; u = 'Nave de recría'; n = 400 })) {
            Send-Api "ganaderia/explotaciones/$($granja.farmId)/animales" @{ crotal = $lote.c; especie = 'AVICOLA'
                subtipo = $lote.s; ubicacion = $lote.u; cabezas = $lote.n } | Out-Null
        }
        '  creada: Granja Avícola El Corral (3 lotes, 2500 gallinas)'
    }
} catch { Write-Warning 'No se pudo crear la granja de gallinas: reinicia la aplicación para que cargue la especie nueva.' }

'Semana en la clínica'
$mascotas = 'Kira', 'Simba', 'Thor', 'Kiko', 'Tambor', 'Toby', 'Nube', 'Rocky', 'Pipo', 'Manchas', 'Bigotes'
$visitas = 'Vacunación anual', 'Control de peso', 'Revisión de piel', 'Desparasitación', 'Limpieza dental', 'Cojera', 'Revisión de oídos'
$avisos = @(
    @{ c = 'VACUNACION'; t = 'Recordatorio de vacuna' }, @{ c = 'REVISION'; t = 'Llamar para revisión' },
    @{ c = 'TRATAMIENTO'; t = 'Seguimiento del tratamiento' }, @{ c = 'ESTACIONAL'; t = 'Antiparasitario de temporada' })
$fin = $ahora.Date.AddDays(12 - [int]$ahora.DayOfWeek)   # viernes de la semana que viene
for ($dia = $ahora.Date; $dia -le $fin; $dia = $dia.AddDays(1)) {
    if ($dia.DayOfWeek -in 'Saturday', 'Sunday' -or $dia.ToString('MM-dd') -eq '12-25') { continue }
    $k = $dia.DayOfYear
    foreach ($i in 0..2) {
        Add-Cita $mascotas[($k * 4 + $i) % $mascotas.Count] $dia.AddHours(@(12, 16, 17.5)[$i]) $visitas[($k * 3 + $i) % $visitas.Count] 'SCHEDULED'
    }
    $p = Get-Paciente $mascotas[($k * 4 + 3) % $mascotas.Count]
    $aviso = $avisos[$k % $avisos.Count]
    if ($p) {
        try {
            Send-Api 'clinica/avisos' @{ pacienteId = $p.id; categoria = $aviso.c; titulo = $aviso.t; fechaObjetivo = $dia.ToString('yyyy-MM-dd') } | Out-Null
            "  creado: aviso de $($p.nombre) ($($dia.ToString('dd/MM')))"
        } catch { "  ya estaba: aviso de $($p.nombre) ($($dia.ToString('dd/MM')))" }
    }
}

''
'Para teclear en directo: aviso de ES2800100001-001 «No come desde esta mañana».'
'Para la entrada de ganado (cambia los números en cada ensayo): ES9100000001  ES9100000002  ES9100000003'
