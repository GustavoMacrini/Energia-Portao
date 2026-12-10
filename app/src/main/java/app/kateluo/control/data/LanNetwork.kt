package app.kateluo.control.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

/**
 * Encontra a rede Wi-Fi/cabo, mesmo que ela não seja a rede padrão do Android.
 * Sem internet no Wi-Fi, o Android passa a usar os dados móveis, que não alcançam a tomada.
 */
class LanNetwork(context: Context) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)

    fun find(): Network? {
        @Suppress("DEPRECATION") // a alternativa exige manter um callback sempre ativo
        return manager.allNetworks.firstOrNull { network ->
            val caps = manager.getNetworkCapabilities(network) ?: return@firstOrNull false
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
        }
    }
}
