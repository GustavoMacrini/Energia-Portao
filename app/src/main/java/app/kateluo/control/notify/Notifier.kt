package app.kateluo.control.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import app.kateluo.control.MainActivity
import app.kateluo.control.R
import app.kateluo.control.domain.Problem
import app.kateluo.control.domain.TurnOnOutcome
import app.kateluo.control.domain.formatDuration

/** De onde veio o pedido de ligar. */
enum class Origin { BUTTON, ARRIVAL }

/**
 * Avisos no celular. O Mi Fitness repassa as notificações do app para o relógio, então o
 * aviso de "portão ligado" também aparece no pulso.
 */
class Notifier(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_GATE, "Acionamento do portão", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Avisa quando a tomada do portão é ligada ou quando a chegada automática falha."
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_STATUS, "Chegada automática", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Avisa quando a chegada automática para de funcionar."
            }
        )
    }

    fun canNotify(): Boolean = manager.areNotificationsEnabled() && (
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )

    /** Avisa o resultado. Pelo botão, só o que interessa fora da tela: ligou ou ficou sem confirmação. */
    fun report(origin: Origin, outcome: TurnOnOutcome, now: Long = System.currentTimeMillis()) {
        val arrival = origin == Origin.ARRIVAL
        val how = if (arrival) "Ao chegar em casa" else "Pelo botão do app"
        when (outcome) {
            is TurnOnOutcome.TurnedOn -> {
                val left = outcome.timer?.remainingSeconds(now)?.takeIf { it > 0 }
                val text = if (left != null) "$how. Energia por ${formatDuration(left)}." else "$how."
                post(ID_GATE, CHANNEL_GATE, "Portão ligado", text, outcome.timer?.end?.takeIf { left != null })
            }
            TurnOnOutcome.AlreadyOn ->
                if (arrival) post(ID_GATE, CHANNEL_GATE, "Portão já estava ligado", "$how. Nenhum comando enviado.")
            TurnOnOutcome.Unconfirmed -> post(
                ID_GATE, CHANNEL_GATE, "Portão: sem confirmação",
                "$how. O comando foi enviado, mas a tomada não confirmou. Abra o app para conferir.",
            )
            is TurnOnOutcome.Failed ->
                if (arrival) post(ID_GATE, CHANNEL_GATE, "Portão NÃO foi ligado", "Ao chegar: ${problemText(outcome.problem)}")
            TurnOnOutcome.Busy -> Unit
        }
    }

    /** A chegada automática parou: o Android removeu as cercas (localização desligada, por exemplo). */
    fun arrivalPaused(reason: String) =
        post(ID_STATUS, CHANNEL_STATUS, "Chegada automática pausada", reason)

    fun clearArrivalPaused() = manager.cancel(ID_STATUS)

    private fun post(id: Int, channel: String, title: String, text: String, countdownTo: Long? = null) {
        if (!canNotify()) return
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = android.app.Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notificacao)
            .setColor(context.getColor(R.color.icon_background))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(android.app.Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(android.app.Notification.CATEGORY_STATUS)
            .setShowWhen(true)
        if (countdownTo != null) {
            // Contagem regressiva na notificação, que some quando a energia deve acabar.
            builder.setWhen(countdownTo).setUsesChronometer(true).setChronometerCountDown(true)
                .setTimeoutAfter((countdownTo - System.currentTimeMillis()).coerceAtLeast(1_000))
        }
        try {
            manager.notify(id, builder.build())
        } catch (_: SecurityException) {
            // Permissão retirada entre a checagem e o aviso.
        }
    }

    private companion object {
        const val CHANNEL_GATE = "portao"
        const val CHANNEL_STATUS = "chegada"
        const val ID_GATE = 1
        const val ID_STATUS = 2
    }
}

/** Textos curtos dos problemas, para notificações. */
fun problemText(problem: Problem): String = when (problem) {
    Problem.NOT_CONFIGURED -> "a tomada não está configurada."
    Problem.NO_CONNECTION -> "sem internet no celular."
    Problem.PLUG_OFFLINE -> "a tomada está sem energia ou sem Wi-Fi."
    Problem.UNCONFIRMED -> "a tomada não confirmou."
    Problem.BAD_CREDENTIALS -> "a Tuya recusou o acesso."
    Problem.CLOUD_EXPIRED -> "o acesso da Tuya venceu ou atingiu o limite."
    Problem.PHONE_CLOCK -> "a data e a hora do celular estão erradas."
    Problem.OTHER -> "erro inesperado da Tuya."
}
