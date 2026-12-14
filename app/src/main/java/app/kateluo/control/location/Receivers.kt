package app.kateluo.control.location

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.kateluo.control.KateluoApp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Acordado pelo Play Services quando o celular cruza uma cerca, mesmo com o app fechado. */
class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as KateluoApp
        val pending = goAsync()
        app.scope.launch {
            try {
                // O Android dá cerca de um minuto a um receptor em segundo plano.
                withTimeoutOrNull(RECEIVER_LIMIT_MS) { app.arrival.onGeofenceEvent(intent) }
            } finally {
                pending.finish()
            }
        }
    }
}

/** O Android apaga as cercas ao reiniciar o celular ou atualizar o app: registra de novo. */
class RestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext as KateluoApp
        val pending = goAsync()
        app.scope.launch {
            try {
                withTimeoutOrNull(RECEIVER_LIMIT_MS) { app.arrival.sync() }
            } finally {
                pending.finish()
            }
        }
    }
}

private const val RECEIVER_LIMIT_MS = 50_000L
