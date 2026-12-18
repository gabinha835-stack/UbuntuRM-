package com.joyconxr.bluetooth

/**
 * Como os bytes HID de um Joy-Con chegam ao app. O Android sem root não entrega
 * reports crus (ver docs/ARCHITECTURE.md), então o transporte é plugável:
 *  - HidrawTransport  (root / Shizuku)      -> a implementar
 *  - UdpBridgeTransport (PC/RPi com Joy-Con) -> a implementar
 */
interface JoyConTransport {
    val side: JoyConSide
    val isConnected: Boolean

    /** Chamado a cada report de entrada completo (byte 0 = id do report). */
    fun setListener(listener: (ByteArray) -> Unit)

    /** Envia um output report cru (byte 0 = id). */
    fun write(report: ByteArray): Boolean

    fun start()
    fun stop()
}
