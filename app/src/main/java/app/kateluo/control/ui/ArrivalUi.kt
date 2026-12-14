package app.kateluo.control.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kateluo.control.domain.ArrivalSettings
import app.kateluo.control.domain.ArrivalState
import app.kateluo.control.location.RegisterResult
import java.text.DateFormat
import java.util.Date

/** Pede a permissão de notificações ao abrir o app (Android 13 ou mais novo), se ainda não houver. */
@Composable
internal fun AskNotificationPermission(model: MainViewModel) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (!model.notifier.canNotify()) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

/** Muda a cada volta para a tela: força reler permissões alteradas nos ajustes do Android. */
@Composable
private fun rememberResumeCount(onResume: () -> Unit = {}): Int {
    var count by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        count++
        onResume()
    }
    return count
}

@Composable
internal fun NotificationSection(model: MainViewModel) {
    val resumes = rememberResumeCount()
    val allowed = remember(resumes) { model.notifier.canNotify() }
    val context = LocalContext.current
    // Se o Android não mostrar mais o pedido (negado antes), abre os ajustes do app.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) openAppSettings(context)
    }

    val notify by model.notifyOnTurnOn.collectAsStateWithLifecycle()

    Section("Avisos")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(
            notify, role = Role.Switch, onValueChange = { model.saveNotifyOnTurnOn(it) },
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text("Avisar quando o portão ligar", style = MaterialTheme.typography.bodyLarge)
            Note(
                "Notificação a cada acionamento, pelo botão ou pela chegada. Para ver no relógio, ative o " +
                    "Energia Portão no Mi Fitness, em Notificações de apps."
            )
        }
        Switch(notify, onCheckedChange = null)
    }
    if (!notify) return
    if (allowed) {
        Note("Notificações permitidas.")
    } else {
        Warning("As notificações estão bloqueadas.")
        Button({
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                openAppSettings(context)
            }
        }) { Text("Permitir notificações") }
    }
}

/** Campo numérico com limites. Só salva um valor válido e diferente do atual. */
@Composable
private fun NumberSetting(
    label: String, unit: String, value: Int, range: IntRange, note: String, onSave: (Int) -> Unit,
) {
    var text by rememberSaveable(value) { mutableStateOf(value.toString()) }
    val number = text.toIntOrNull()
    val valid = number != null && number in range
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            text, { text = it.filter(Char::isDigit).take(5) }, Modifier.weight(1f),
            label = { Text("$label ($unit)") }, singleLine = true, isError = !valid,
            supportingText = { Text(if (valid) note else "Use de ${range.first} a ${range.last} $unit.") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Button(
            { number?.let(onSave) }, Modifier.padding(top = 8.dp).heightIn(min = 48.dp),
            enabled = valid && number != value,
        ) { Text("Salvar") }
    }
}

@Composable
internal fun ArrivalSection(model: MainViewModel) {
    val context = LocalContext.current
    val settings by model.arrivalSettings.collectAsStateWithLifecycle()
    val state by model.arrivalState.collectAsStateWithLifecycle()
    val status by model.arrivalStatus.collectAsStateWithLifecycle()
    val locating by model.locating.collectAsStateWithLifecycle()
    val locateFailed by model.locateFailed.collectAsStateWithLifecycle()
    // Ao voltar das telas de permissão, confere tudo de novo e registra as cercas se puder.
    val resumes = rememberResumeCount { model.syncArrival() }
    val geofences = model.geofences
    val foreground = remember(resumes) { geofences.hasForegroundPermission() }
    val background = remember(resumes) { geofences.hasBackgroundPermission() }
    val batteryFree = remember(resumes) { isIgnoringBatteryOptimizations(context) }

    val askForeground = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        model.syncArrival()
    }
    val askBackground = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        model.syncArrival()
    }

    Section("Chegada automática")
    Text(
        "Liga o portão quando você volta para casa depois de ficar fora por um tempo. " +
            "Em casa, ou numa saída rápida, nada é ligado. Funciona com o app fechado: o Android " +
            "acorda o app só quando o celular chega perto de casa. Precisa de internet na chegada.",
        style = MaterialTheme.typography.bodyMedium,
    )

    // 1. Permissões, uma de cada vez.
    when {
        !foreground -> {
            Note("Passo 1: permitir a localização.")
            Button({
                askForeground.launch(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                )
            }) { Text("Permitir localização") }
        }
        !background -> {
            Note("Passo 2: na tela que abrir, escolha \"Permitir o tempo todo\" e use a localização precisa.")
            Button({
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    askBackground.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                }
            }) { Text("Permitir o tempo todo") }
            OutlinedButton({ openAppSettings(context) }) { Text("Abrir ajustes do app") }
        }
        else -> Note("Localização permitida o tempo todo.")
    }
    if (!batteryFree) {
        Note("Recomendado: tirar o app da economia de bateria, para o Android não adormecê-lo.")
        OutlinedButton({ askBatteryExemption(context) }) { Text("Não restringir a bateria") }
    }

    // 2. A casa.
    val home = settings.home
    Text(
        if (home == null) "Casa ainda não marcada."
        else "Casa marcada (precisão de ±${home.accuracyMeters.toInt()} m).",
        style = MaterialTheme.typography.bodyLarge,
    )
    Button({ model.markHome() }, enabled = foreground && !locating) {
        Text(if (locating) "Localizando…" else if (home == null) "Marcar casa aqui" else "Marcar casa de novo")
    }
    Note("Faça isso parado em frente ao portão, com a localização precisa ligada.")
    if (locateFailed) Warning("Não foi possível obter a posição. Ligue a localização e tente ao ar livre.")
    if (home != null && home.accuracyMeters > 50) {
        Warning("A posição ficou imprecisa. Tente marcar de novo ao ar livre.")
    }

    // 3. Distâncias e tempo. Cada campo é salvo pelo seu botão.
    NumberSetting(
        label = "Distância de chegada", unit = "m", value = settings.nearMeters,
        range = ArrivalSettings.NEAR_RANGE.first..(settings.farMeters - ArrivalSettings.MIN_GAP_METERS),
        note = "Ao entrar neste raio, o portão liga. Quanto maior, mais cedo liga: o Android pode " +
            "levar alguns segundos para notar a chegada.",
        onSave = { model.saveArrival(settings.copy(nearMeters = it)) },
    )
    NumberSetting(
        label = "Distância de saída", unit = "m", value = settings.farMeters, range = settings.farRange,
        note = "Ao passar deste raio, conta como fora de casa. Deve ser bem maior que a de chegada, " +
            "para erros do GPS em casa não contarem como saída.",
        onSave = { model.saveArrival(settings.copy(farMeters = it)) },
    )
    NumberSetting(
        label = "Tempo mínimo fora", unit = "min", value = settings.minAwayMinutes,
        range = ArrivalSettings.MIN_AWAY_RANGE,
        note = "Voltando antes disso, nada liga.",
        onSave = { model.saveArrival(settings.copy(minAwayMinutes = it)) },
    )

    // 4. Ligar e desligar a função.
    val canEnable = home != null && foreground && background
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(
            settings.enabled, enabled = canEnable || settings.enabled, role = Role.Switch,
            onValueChange = { model.saveArrival(settings.copy(enabled = it)) },
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text("Ligar ao chegar em casa", style = MaterialTheme.typography.bodyLarge)
            if (!canEnable && !settings.enabled) Note("Permita a localização e marque a casa antes.")
        }
        Switch(settings.enabled, onCheckedChange = null, enabled = canEnable || settings.enabled)
    }
    ArrivalStatus(settings, state, status)
}

@Composable
private fun ArrivalStatus(settings: ArrivalSettings, state: ArrivalState, status: RegisterResult?) {
    if (!settings.enabled) return
    when (status) {
        RegisterResult.NO_PERMISSION -> Warning("Pausada: falta a permissão de localização o tempo todo.")
        RegisterResult.LOCATION_OFF -> Warning("Pausada: a localização do celular está desligada.")
        RegisterResult.FAILED -> Warning("Não foi possível ativar. Confira o Google Play Services e tente de novo.")
        null -> Note("Verificando…")
        RegisterResult.REMOVED, RegisterResult.ACTIVE -> {
            val since = state.awaySince
            if (since == null) {
                Note("Ativa. Esperando você sair de casa (mais de ${settings.farMeters} m).")
            } else {
                val format = DateFormat.getTimeInstance(DateFormat.SHORT)
                val armedAt = since + settings.minAwayMinutes * 60_000L
                Note(
                    "Ativa. Fora de casa desde ${format.format(Date(since))}. " +
                        "Ao voltar depois das ${format.format(Date(armedAt))}, o portão liga."
                )
            }
        }
    }
}

private fun openAppSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

@SuppressLint("BatteryLife") // app pessoal, instalado fora da Play Store; a chegada precisa rodar em segundo plano
private fun askBatteryExemption(context: Context) {
    try {
        context.startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Exception) {
        openAppSettings(context)
    }
}
