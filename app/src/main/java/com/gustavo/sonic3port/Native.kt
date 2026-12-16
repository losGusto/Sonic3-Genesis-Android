package com.gustavo.sonic3port

import java.nio.ByteBuffer

/** Ponte JNI para o nucleo libretro (Genesis Plus GX). Ver cpp/bridge.cpp. */
object Native {
    init { System.loadLibrary("sonicbridge") }

    @JvmStatic external fun loadCore(corePath: String, systemDir: String, saveDir: String): Boolean
    @JvmStatic external fun loadGame(romPath: String): Boolean
    @JvmStatic external fun avInfo(): DoubleArray
    @JvmStatic external fun runFrame()
    @JvmStatic external fun rewind(): Boolean
    @JvmStatic external fun setRewind(enabled: Boolean)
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
