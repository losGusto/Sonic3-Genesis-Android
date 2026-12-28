package com.gustavo.sonic3port

import java.nio.ByteBuffer

/** Ponte JNI para o nucleo libretro (Genesis Plus GX). Ver cpp/bridge.cpp. */
object Native {
    init { System.loadLibrary("sonicbridge") }

    /** A cada quantos quadros o rebobinar guarda um ponto (igual ao do bridge.cpp). */
    const val REW_INTERVAL = 3

    @JvmStatic external fun loadCore(corePath: String, systemDir: String, saveDir: String): Boolean
    @JvmStatic external fun loadGame(romPath: String): Boolean
    @JvmStatic external fun avInfo(): DoubleArray
    @JvmStatic external fun runFrame()
    @JvmStatic external fun setRewind(enabled: Boolean)
    /** Entra no modo rebobinar; devolve quantos pontos existem (ou -1 se nao ha nada). */
    @JvmStatic external fun rewindBegin(): Int
    /** Vai para o ponto idx (0 = mais antigo, n = agora), desenha a imagem e devolve o ponto real. */
    @JvmStatic external fun rewindSeek(index: Int): Int
    /** Sai do modo rebobinar e segue jogando a partir do ponto atual. */
    @JvmStatic external fun rewindEnd()
    @JvmStatic external fun getFrame(buf: ByteBuffer, peek: Boolean): Int
    @JvmStatic external fun readAudio(out: ShortArray): Int
    @JvmStatic external fun clearAudio()
    @JvmStatic external fun setInput(port: Int, mask: Int)
    @JvmStatic external fun serialize(): ByteArray?
    @JvmStatic external fun unserialize(data: ByteArray): Boolean
    @JvmStatic external fun saveRam(): ByteArray?
    @JvmStatic external fun loadSaveRam(data: ByteArray)
    @JvmStatic external fun setOption(key: String, value: String)
    @JvmStatic external fun setControllerDevice(port: Int, device: Int)
    @JvmStatic external fun cheatReset()
    @JvmStatic external fun cheatSet(index: Int, enabled: Boolean, code: String)
    @JvmStatic external fun reset()
    @JvmStatic external fun shutdown()
}
