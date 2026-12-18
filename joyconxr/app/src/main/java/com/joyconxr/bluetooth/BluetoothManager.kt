package com.joyconxr.bluetooth

import android.content.Context
import android.bluetooth.BluetoothManager as SystemBluetoothManager

data class PairedJoyCon(val name: String, val address: String, val side: JoyConSide)

/**
 * Identifica Joy-Cons já pareados pelo Android (Configurações > Bluetooth).
 * O pareamento em si é feito pelo sistema: segure o botão de sincronização do
 * Joy-Con (lateral) até as luzes piscarem e pareie nas configurações.
 *
 * Este módulo NÃO lê sensores: a leitura de IMU depende de um [JoyConTransport].
 */
class BluetoothManager(private val context: Context) {

    private val adapter by lazy {
        context.getSystemService(SystemBluetoothManager::class.java)?.adapter
    }

    val isSupported: Boolean get() = adapter != null
    val isEnabled: Boolean get() = adapter?.isEnabled == true

    /** Lista Joy-Cons pareados. Vazia sem permissão BLUETOOTH_CONNECT ou sem Bluetooth. */
    fun pairedJoyCons(): List<PairedJoyCon> = try {
        adapter?.bondedDevices.orEmpty().mapNotNull { d ->
            val name = d.name ?: return@mapNotNull null
            if (!name.contains("Joy-Con")) return@mapNotNull null
            val side = when {
                name.contains("(L)") -> JoyConSide.LEFT
                name.contains("(R)") -> JoyConSide.RIGHT
                else -> JoyConSide.UNKNOWN
            }
            PairedJoyCon(name, d.address, side)
        }
    } catch (_: SecurityException) {
        emptyList()
    }
}
