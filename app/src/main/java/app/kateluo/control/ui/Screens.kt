package app.kateluo.control.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.kateluo.control.data.PlugConfig
import app.kateluo.control.data.isPrivateIpv4
import app.kateluo.control.domain.AutoOff
import app.kateluo.control.domain.DurationSetting
import app.kateluo.control.domain.PlugSnapshot
import app.kateluo.control.domain.PowerState
import app.kateluo.control.domain.Problem
import app.kateluo.control.domain.Route
import app.kateluo.control.domain.formatDuration
import app.kateluo.control.tuya.CloudCredentials
import app.kateluo.control.tuya.CloudDevice
import app.kateluo.control.tuya.TuyaRegion
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

private enum class Screen { MAIN, SETTINGS, SETUP }

@Composable
fun KateluoScreens(model: MainViewModel = viewModel()) = KateluoTheme {
    var screen by rememberSaveable { mutableStateOf(Screen.MAIN) }
    val configState by model.config.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            when (val state = configState) {
                ConfigState.Loading -> Unit
                ConfigState.Missing -> SetupScreen(model, onBack = null)
                is ConfigState.Ready -> {
                    when (screen) {
                        Screen.MAIN -> MainScreen(model, state.config) { screen = Screen.SETTINGS }
                        Screen.SETTINGS -> SettingsScreen(
                            model, state.config,
                            onReconnect = { screen = Screen.SETUP }, onBack = { screen = Screen.MAIN },
                        )
                        Screen.SETUP -> {
                            SetupScreen(model, onBack = { screen = Screen.SETTINGS })
                            // A configuração muda de objeto quando uma nova conexão é salva.
                            val initial = remember { state.config }
                            LaunchedEffect(state.config) { if (state.config !== initial) screen = Screen.MAIN }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Tela principal

@Composable
private fun MainScreen(model: MainViewModel, config: PlugConfig, onSettings: () -> Unit) {
    val snapshot by model.snapshot.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.poll() } }
    AskNotificationPermission(model)
    // Confere as cercas da chegada automática sempre que o app é aberto.
    LaunchedEffect(Unit) { model.syncArrival() }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(snapshot.timer) {
        while (snapshot.timer != null) {
            now = System.currentTimeMillis()
            delay(200)
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(config.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = onSettings) { Text("Ajustes", fontSize = 16.sp) }
        }
        Spacer(Modifier.size(28.dp))

        Text(
            stateTitle(snapshot),
            fontSize = 34.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Spacer(Modifier.size(28.dp))
        PowerButton(snapshot, now, onClick = { model.turnOn() })
        Spacer(Modifier.size(24.dp))
        Countdown(snapshot, now)
        Spacer(Modifier.size(16.dp))
        Messages(snapshot)
    }
}

private fun stateTitle(snapshot: PlugSnapshot) = when {
    snapshot.reading?.state == PowerState.ON -> "LIGADA"
    snapshot.reading?.state == PowerState.OFF -> "DESLIGADA"
    !snapshot.loaded -> "CONSULTANDO…"
    snapshot.problem == Problem.UNCONFIRMED -> "SEM CONFIRMAÇÃO"
    else -> "SEM CONEXÃO"
}

@Composable
private fun PowerButton(snapshot: PlugSnapshot, now: Long, onClick: () -> Unit) {
    val state = snapshot.reading?.state
    val color by animateColorAsState(
        when (state) {
            PowerState.ON -> PlugColors.on
            PowerState.OFF -> PlugColors.off
            null -> PlugColors.unknown
        },
        label = "cor",
    )
    val busy = snapshot.turningOn
    val description = when {
        busy -> "Ligando a tomada"
        state == PowerState.ON -> "A tomada já está ligada. Tocar só atualiza o estado"
        else -> "Ligar a tomada"
    }
    val track = MaterialTheme.colorScheme.surfaceVariant
    val fraction = snapshot.timer?.takeIf { state == PowerState.ON }?.fraction(now) ?: 0f

    Box(Modifier.size(264.dp), contentAlignment = Alignment.Center) {
        // Anel: parte do tempo que ainda resta.
        Canvas(Modifier.fillMaxSize().padding(5.dp)) {
            val stroke = Stroke(10.dp.toPx(), cap = StrokeCap.Round)
            drawArc(track, 0f, 360f, false, style = stroke)
            if (fraction > 0f) drawArc(PlugColors.on, -90f, 360f * fraction, false, style = stroke)
        }
        Box(
            Modifier.size(220.dp).clip(CircleShape).background(color)
                .clickable(enabled = !busy, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(72.dp), color = Color.White, strokeWidth = 6.dp)
            } else {
                Column(
                    Modifier.clearAndSetSemantics { }, horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (state == PowerState.ON) CheckMark() else PowerMark()
                    Spacer(Modifier.size(12.dp))
                    Text(
                        if (state == PowerState.ON) "Ligada" else "Ligar",
                        color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun PowerMark() = Canvas(Modifier.size(72.dp)) {
    val stroke = Stroke(7.dp.toPx(), cap = StrokeCap.Round)
    val inset = 6.dp.toPx()
    drawArc(
        Color.White, -50f, 280f, false, topLeft = Offset(inset, inset),
        size = androidx.compose.ui.geometry.Size(size.width - 2 * inset, size.height - 2 * inset), style = stroke,
    )
    drawLine(
        Color.White, Offset(center.x, 2.dp.toPx()), Offset(center.x, center.y - 2.dp.toPx()),
        7.dp.toPx(), StrokeCap.Round,
    )
}

@Composable
private fun CheckMark() = Canvas(Modifier.size(72.dp)) {
    val width = 8.dp.toPx()
    val low = Offset(size.width * .42f, size.height * .74f)
    drawLine(Color.White, Offset(size.width * .16f, size.height * .5f), low, width, StrokeCap.Round)
    drawLine(Color.White, low, Offset(size.width * .86f, size.height * .26f), width, StrokeCap.Round)
}

@Composable
private fun Countdown(snapshot: PlugSnapshot, now: Long) {
    val timer = snapshot.timer
    val state = snapshot.reading?.state
    if (state == PowerState.OFF) return
    if (timer == null) {
        if (state == PowerState.ON && snapshot.reading?.autoOff?.enabled != false) Note("Tempo restante desconhecido")
        return
    }
    val left = timer.remainingSeconds(now)
    if (left > 0) {
        Text(
            formatDuration(left), fontSize = 56.sp, fontWeight = FontWeight.Light,
            style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
        )
        Note(if (state == null) "Estimativa, sem conexão com a tomada" else "Tempo restante aproximado")
    } else if (state == PowerState.ON) {
        Note("Aguardando a tomada desligar…")
    }
}

@Composable
private fun Messages(snapshot: PlugSnapshot) {
    val reading = snapshot.reading
    if (reading != null) {
        if (reading.autoOff?.enabled == false) {
            Warning(
                "O desligamento automático está desativado na tomada. Ela não vai desligar sozinha. " +
                    "Ative-o no Smart Life."
            )
        }
        Note(if (reading.route == Route.LOCAL) "Conectado pela rede de casa" else "Conectado pela internet")
        return
    }
    snapshot.problem?.let { Warning(problemText(it)) }
    snapshot.lastSeen?.let {
        val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it.at))
        Note("Última leitura: ${if (it.state == PowerState.ON) "ligada" else "desligada"}, às $time")
    }
}

private fun problemText(problem: Problem) = when (problem) {
    Problem.NOT_CONFIGURED -> "Configure a tomada em Ajustes."
    Problem.NO_CONNECTION -> "Não foi possível falar com a tomada. Verifique a internet do celular."
    Problem.PLUG_OFFLINE -> "A tomada está sem energia ou sem Wi-Fi."
    Problem.UNCONFIRMED ->
        "O comando foi enviado, mas a tomada não confirmou. Espere o estado atualizar antes de tentar de novo."
    Problem.BAD_CREDENTIALS -> "A Tuya recusou o acesso. Confira os dados e as permissões do projeto."
    Problem.CLOUD_EXPIRED ->
        "O acesso pela internet venceu ou atingiu o limite. Renove o IoT Core em platform.tuya.com. " +
            "Enquanto isso, use o Smart Life."
    Problem.PHONE_CLOCK -> "A data e a hora do celular estão incorretas. Ative o ajuste automático."
    Problem.OTHER -> "A Tuya respondeu com um erro inesperado. Tente de novo em alguns minutos."
}

// ---------------------------------------------------------------- Ajustes

private val presets = listOf(5, 60, 120, 300, 900, 1800, 3600)

private fun shortDuration(seconds: Int) = when {
    seconds % 60 != 0 && seconds > 60 -> "${seconds / 60} min ${seconds % 60} s"
    seconds < 60 -> "$seconds s"
    else -> "${seconds / 60} min"
}

@Composable
private fun SettingsScreen(model: MainViewModel, config: PlugConfig, onReconnect: () -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val duration by model.duration.collectAsStateWithLifecycle()
    val snapshot by model.snapshot.collectAsStateWithLifecycle()
    FormColumn("Ajustes", onBack) {
        Section("Contagem na tela")
        Text(
            "A contagem é só informativa. Quem desliga é a tomada, pelo tempo configurado no Smart Life.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(
                duration.followPlug, role = Role.Switch,
                onValueChange = { model.saveDuration(duration.copy(followPlug = it)) },
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Usar o tempo da tomada", style = MaterialTheme.typography.bodyLarge)
                Note(plugDurationText(snapshot.reading?.autoOff))
            }
            Switch(duration.followPlug, onCheckedChange = null)
        }
        if (!duration.followPlug || snapshot.reading?.autoOff == null) ManualDuration(duration, model::saveDuration)

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        NotificationSection(model)

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        ArrivalSection(model)

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Section("Rede de casa (opcional)")
        Text(
            "Com o IP da tomada, o app fala direto com ela quando o Wi-Fi a alcança, mesmo sem internet. " +
                "Reserve esse IP no roteador para ele não mudar.",
            style = MaterialTheme.typography.bodyMedium,
        )
        var ip by rememberSaveable(config.localIp) { mutableStateOf(config.localIp) }
        val trimmed = ip.trim()
        val valid = trimmed.isEmpty() || isPrivateIpv4(trimmed)
        OutlinedTextField(
            ip, { ip = it }, Modifier.fillMaxWidth(), label = { Text("IP da tomada") }, singleLine = true,
            isError = !valid,
            supportingText = { if (!valid) Text("Use um IP da rede de casa, como 192.168.0.10.") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        Button(
            { model.saveLocalIp(trimmed) }, enabled = valid && trimmed != config.localIp,
        ) { Text("Salvar IP") }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Section("Conexão")
        Text(
            "Refaça a conexão se a tomada for pareada de novo ou se você trocar de projeto na Tuya.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedButton(onReconnect) { Text("Refazer conexão") }
    }
}

private fun plugDurationText(autoOff: AutoOff?) = when {
    autoOff == null -> "Ainda não foi possível ler o tempo da tomada."
    autoOff.enabled -> "Configurado agora: ${shortDuration(autoOff.seconds)}"
    else -> "O desligamento automático está desativado na tomada."
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ManualDuration(duration: DurationSetting, onSave: (DurationSetting) -> Unit) {
    Text("Duração mostrada", style = MaterialTheme.typography.bodyLarge)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        presets.forEach { seconds ->
            FilterChip(
                selected = duration.manualSeconds == seconds,
                onClick = { onSave(duration.copy(manualSeconds = seconds)) },
                label = { Text(shortDuration(seconds), fontSize = 16.sp) },
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
    var custom by rememberSaveable { mutableStateOf("") }
    val seconds = custom.toIntOrNull()?.takeIf { it in 1..86_400 }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            custom, { custom = it.filter(Char::isDigit).take(5) }, Modifier.weight(1f),
            label = { Text("Outro, em segundos") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Button({ seconds?.let { onSave(duration.copy(manualSeconds = it)) } }, enabled = seconds != null) {
            Text("Usar")
        }
    }
    Note("Em uso: ${shortDuration(duration.manualSeconds)}. Deve ser igual ao tempo do Smart Life.")
}

// ---------------------------------------------------------------- Conexão inicial

@Composable
private fun SetupScreen(model: MainViewModel, onBack: (() -> Unit)?) {
    if (onBack != null) BackHandler(onBack = onBack)
    val setup by model.setup.collectAsStateWithLifecycle()
    // Segredos ficam só em remember: não são gravados no estado salvo da tela.
    var accessId by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var region by rememberSaveable { mutableStateOf(TuyaRegion.US_WEST) }

    FormColumn("Conectar a tomada", onBack) {
        Text(
            "Em platform.tuya.com, abra Cloud, o seu projeto e a aba Overview. " +
                "Copie os dois códigos para cá. Eles ficam cifrados neste celular.",
            style = MaterialTheme.typography.bodyLarge,
        )
        OutlinedTextField(
            accessId, { accessId = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Access ID") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        OutlinedTextField(
            secret, { secret = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Access Secret") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        Text("Data center do projeto", style = MaterialTheme.typography.bodyLarge)
        Column {
            TuyaRegion.entries.forEach { item ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .selectable(region == item, role = Role.RadioButton) { region = item },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(region == item, onClick = null, Modifier.padding(horizontal = 12.dp))
                    Text(item.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        setup.error?.let { Warning(problemText(it)) }
        setup.choices?.let { Choices(it, model::choose) }
        Button(
            { model.connect(CloudCredentials(region, accessId, secret)) },
            Modifier.fillMaxWidth().heightIn(min = 56.dp),
            enabled = !setup.busy && accessId.isNotEmpty() && secret.isNotEmpty(),
        ) { Text(if (setup.busy) "Conectando…" else "Conectar", fontSize = 18.sp) }
    }
}

@Composable
private fun Choices(devices: List<CloudDevice>, onChoose: (CloudDevice) -> Unit) {
    if (devices.isEmpty()) {
        Warning("Nenhuma tomada neste projeto. Vincule o Smart Life em Devices e confira o data center.")
        return
    }
    if (devices.size == 1) return
    Text("Escolha a tomada", style = MaterialTheme.typography.bodyLarge)
    devices.forEach { device ->
        OutlinedButton({ onChoose(device) }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(device.name) }
    }
}

// ---------------------------------------------------------------- Partes comuns

@Composable
private fun FormColumn(title: String, onBack: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.widthIn(max = 560.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (onBack != null) TextButton(onBack) { Text("‹ Voltar", fontSize = 16.sp) }
        Text(
            title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() },
        )
        content()
    }
}

@Composable
internal fun Section(title: String) = Text(
    title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
    modifier = Modifier.semantics { heading() },
)

@Composable
internal fun Note(text: String) = Text(
    text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
internal fun Warning(text: String) = Text(
    text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error,
    textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 8.dp),
)
