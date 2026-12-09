// MeuDevCoder - assistente de programação offline no celular
// Copyright (C) 2026 Natan
//
// This program is free software: you can redistribute it and/or modify
// it under the terms of the GNU General Public License as published by
// the Free Software Foundation, either version 3 of the License, or
// (at your option) any later version.
//
// This program is distributed in the hope that it will be useful,
// but WITHOUT ANY WARRANTY; without even the implied warranty of
// MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
// GNU General Public License for more details.
//
// You should have received a copy of the GNU General Public License
// along with this program.  If not, see <https://www.gnu.org/licenses/>.
//
// SPDX-License-Identifier: GPL-3.0-or-later

package com.natam.meudevcoder

import android.util.Log

/**
 * JNI bridge to llama.cpp. All native calls must run off the main thread
 * (load and generate block). Callbacks arrive on the same thread that
 * called the native method.
 */
class LlamaEngine {

    interface Listener {
        fun onToken(piece: String)
        fun onFinished(tokenCount: Int, seconds: Double)
        fun onError(message: String)
        fun onLoadProgress(progress: Float)
        fun onLoadFinished(success: Boolean, message: String)
    }

    var listener: Listener? = null

    init {
        System.loadLibrary("meudevcoder")
    }

    external fun nativeLoadModel(path: String, nCtx: Int, nThreads: Int): Boolean
    external fun nativeUnloadModel()
    external fun nativeIsLoaded(): Boolean
    external fun nativeStop()
    external fun nativeGenerate(
        roles: Array<String>,
        contents: Array<String>,
        temperature: Float,
        maxTokens: Int
    )
    external fun nativeLlamaVersion(): String

    // Called from native code (see llama_jni.cpp).
    @Suppress("unused")
    fun onTokenFromNative(piece: String) {
        listener?.onToken(piece)
    }

    @Suppress("unused")
    fun onFinishedFromNative(tokenCount: Int, seconds: Double) {
        listener?.onFinished(tokenCount, seconds)
    }

    @Suppress("unused")
    fun onErrorFromNative(message: String) {
        Log.e(TAG, message)
        listener?.onError(message)
    }

    @Suppress("unused")
    fun onLoadProgressFromNative(progress: Float) {
        listener?.onLoadProgress(progress)
    }

    @Suppress("unused")
    fun onLoadFinishedFromNative(success: Boolean, message: String) {
        listener?.onLoadFinished(success, message)
    }

    fun loadModel(path: String, nCtx: Int = 2048, nThreads: Int = 4) =
        nativeLoadModel(path, nCtx, nThreads)

    fun generate(
        roles: Array<String>,
        contents: Array<String>,
        temperature: Float,
        maxTokens: Int
    ) = nativeGenerate(roles, contents, temperature, maxTokens)

    fun stop() = nativeStop()
    fun isLoaded(): Boolean = nativeIsLoaded()
    fun unload() = nativeUnloadModel()
    fun llamaVersion(): String = nativeLlamaVersion()

    companion object {
        private const val TAG = "MeuDevCoder"
    }
}
