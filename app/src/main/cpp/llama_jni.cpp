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

// JNI bridge between Kotlin and llama.cpp (v1.1.1).
// Runs MeuDevCoder 0.5B (Qwen2.5-Coder-0.5B-Instruct, Q4_K_M) fully offline.
// Model file is NOT embedded: the user picks the .gguf on the phone and the
// app copies it to internal storage. The native side only opens that path.

#include <android/log.h>
#include <atomic>
#include <chrono>
#include <cstring>
#include <jni.h>
#include <string>
#include <vector>

#include "llama.h"

#define TAG "MeuDevCoder"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

static JavaVM * g_vm = nullptr;
static jobject g_engine = nullptr; // global ref to LlamaEngine (Kotlin)
static jmethodID g_onToken = nullptr;
static jmethodID g_onFinished = nullptr;
static jmethodID g_onError = nullptr;
static jmethodID g_onLoadProgress = nullptr;
static jmethodID g_onLoadFinished = nullptr;

static llama_model * g_model = nullptr;
static llama_context * g_ctx = nullptr;
static llama_batch_ext * g_batch = nullptr;
static const llama_vocab * g_vocab = nullptr;
static std::atomic<bool> g_stop{false};
static int g_n_ctx = 2048;

static void callOnToken(JNIEnv * env, const std::string & piece) {
    jstring s = env->NewStringUTF(piece.c_str());
    env->CallVoidMethod(g_engine, g_onToken, s);
    env->DeleteLocalRef(s);
}

static void callOnFinished(JNIEnv * env, int tokens, double seconds) {
    env->CallVoidMethod(g_engine, g_onFinished, tokens, seconds);
}

static void callOnError(JNIEnv * env, const std::string & msg) {
    jstring s = env->NewStringUTF(msg.c_str());
    env->CallVoidMethod(g_engine, g_onError, s);
    env->DeleteLocalRef(s);
}

static bool loadProgressCallback(float progress, void * user_data) {
    JNIEnv * env = static_cast<JNIEnv *>(user_data);
    env->CallVoidMethod(g_engine, g_onLoadProgress, progress);
    return true; // keep loading
}

static void batchSetTokens(llama_batch_ext * batch, const llama_token * tokens,
                           int32_t n_tokens, llama_pos pos_0) {
    llama_batch_ext_clear(batch);
    for (int32_t i = 0; i < n_tokens; ++i) {
        const int32_t idx = llama_batch_ext_add_token(batch, 0, tokens[i]);
        const llama_pos pos = pos_0 + i;
        llama_batch_ext_set_pos(batch, idx, &pos);
    }
    llama_batch_ext_set_output_logits(batch, n_tokens - 1, true);
}

extern "C" {

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM * vm, void *) {
    g_vm = vm;
    return JNI_VERSION_1_6;
}

JNIEXPORT jboolean JNICALL
Java_com_natam_meudevcoder_LlamaEngine_nativeLoadModel(
        JNIEnv * env, jobject thiz, jstring jPath, jint nCtx, jint nThreads) {
    if (g_model) {
        return JNI_TRUE; // already loaded
    }
    if (!g_engine) {
        g_engine = env->NewGlobalRef(thiz);
        jclass cls = env->GetObjectClass(thiz);
        g_onToken = env->GetMethodID(cls, "onTokenFromNative", "(Ljava/lang/String;)V");
        g_onFinished = env->GetMethodID(cls, "onFinishedFromNative", "(ID)V");
        g_onError = env->GetMethodID(cls, "onErrorFromNative", "(Ljava/lang/String;)V");
        g_onLoadProgress = env->GetMethodID(cls, "onLoadProgressFromNative", "(F)V");
        g_onLoadFinished = env->GetMethodID(cls, "onLoadFinishedFromNative", "(ZLjava/lang/String;)V");
    }

    const char * path = env->GetStringUTFChars(jPath, nullptr);
    std::string modelPath(path);
    env->ReleaseStringUTFChars(jPath, path);

    g_n_ctx = nCtx;

    llama_log_set([](enum ggml_log_level level, const char * text, void *) {
        if (level >= GGML_LOG_LEVEL_ERROR) {
            LOGE("%s", text);
        }
    }, nullptr);

    llama_backend_init();

    llama_model_params model_params = llama_model_default_params();
    model_params.n_gpu_layers = 0; // CPU only (Galaxy A31 has no usable GPU backend)
    model_params.load_mode = LLAMA_LOAD_MODE_MMAP; // low RAM: map the file instead of loading it all
    model_params.progress_callback = loadProgressCallback;
    model_params.progress_callback_user_data = env;

    g_model = llama_model_load_from_file(modelPath.c_str(), model_params);
    if (!g_model) {
        std::string msg = "Nao foi possivel abrir o modelo: " + modelPath;
        env->CallVoidMethod(g_engine, g_onLoadFinished, JNI_FALSE,
                            env->NewStringUTF(msg.c_str()));
        return JNI_FALSE;
    }
    g_vocab = llama_model_get_vocab(g_model);

    llama_context_params ctx_params = llama_context_default_params();
    ctx_params.n_ctx = (uint32_t) nCtx;
    ctx_params.n_batch = 512;
    ctx_params.n_threads = nThreads;
    ctx_params.n_threads_batch = nThreads;
    ctx_params.n_seq_max = 1;

    g_ctx = llama_init_from_model(g_model, ctx_params);
    if (!g_ctx) {
        llama_model_free(g_model);
        g_model = nullptr;
        const char * msg = "Nao foi possivel criar o contexto do modelo.";
        env->CallVoidMethod(g_engine, g_onLoadFinished, JNI_FALSE,
                            env->NewStringUTF(msg));
        return JNI_FALSE;
    }

    g_batch = llama_batch_ext_init(g_ctx);

    env->CallVoidMethod(g_engine, g_onLoadFinished, JNI_TRUE,
                        env->NewStringUTF("Modelo carregado."));
    LOGI("model loaded: %s (n_ctx=%d, threads=%d)", modelPath.c_str(), nCtx, (int) nThreads);
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_natam_meudevcoder_LlamaEngine_nativeUnloadModel(JNIEnv * env, jobject) {
    g_stop = true;
    if (g_batch) { llama_batch_ext_free(g_batch); g_batch = nullptr; }
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    g_vocab = nullptr;
    if (g_engine) { env->DeleteGlobalRef(g_engine); g_engine = nullptr; }
}

JNIEXPORT jboolean JNICALL
Java_com_natam_meudevcoder_LlamaEngine_nativeIsLoaded(JNIEnv *, jobject) {
    return g_model && g_ctx ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_natam_meudevcoder_LlamaEngine_nativeStop(JNIEnv *, jobject) {
    g_stop = true;
}

JNIEXPORT void JNICALL
Java_com_natam_meudevcoder_LlamaEngine_nativeGenerate(
        JNIEnv * env, jobject, jobjectArray jRoles, jobjectArray jContents,
        jfloat temperature, jint maxTokens) {
    if (!g_model || !g_ctx || !g_batch) {
        callOnError(env, "Modelo nao carregado.");
        return;
    }
    g_stop = false;

    const jsize n_msg = env->GetArrayLength(jRoles);
    std::vector<std::string> roles(n_msg), contents(n_msg);
    std::vector<llama_chat_message> messages(n_msg);
    for (jsize i = 0; i < n_msg; ++i) {
        jstring jr = (jstring) env->GetObjectArrayElement(jRoles, i);
        jstring jc = (jstring) env->GetObjectArrayElement(jContents, i);
        const char * r = env->GetStringUTFChars(jr, nullptr);
        const char * c = env->GetStringUTFChars(jc, nullptr);
        roles[i] = r;
        contents[i] = c;
        env->ReleaseStringUTFChars(jr, r);
        env->ReleaseStringUTFChars(jc, c);
        env->DeleteLocalRef(jr);
        env->DeleteLocalRef(jc);
        messages[i].role = roles[i].c_str();
        messages[i].content = contents[i].c_str();
    }

    // Format with the model's own Qwen chat template, ending with the
    // assistant turn header so generation continues the answer.
    const char * tmpl = llama_model_chat_template(g_model, nullptr);
    std::vector<char> formatted(4096);
    int len = llama_chat_apply_template(tmpl, messages.data(), messages.size(),
                                        true, formatted.data(), (int32_t) formatted.size());
    if (len > (int32_t) formatted.size()) {
        formatted.resize(len);
        len = llama_chat_apply_template(tmpl, messages.data(), messages.size(),
                                        true, formatted.data(), (int32_t) formatted.size());
    }
    if (len < 0) {
        callOnError(env, "Falha ao aplicar o modelo de conversa (chat template).");
        return;
    }
    std::string prompt(formatted.data(), len);

    // Fresh conversation each turn: clear KV so the full prompt is evaluated.
    llama_memory_clear(llama_get_memory(g_ctx), true);

    // Tokenize the prompt.
    const int n_prompt = -llama_tokenize(g_vocab, prompt.c_str(), (int32_t) prompt.size(),
                                         nullptr, 0, true, true);
    if (n_prompt <= 0) {
        callOnError(env, "Falha ao transformar a pergunta em tokens.");
        return;
    }
    std::vector<llama_token> prompt_tokens(n_prompt);
    if (llama_tokenize(g_vocab, prompt.c_str(), (int32_t) prompt.size(),
                       prompt_tokens.data(), (int32_t) prompt_tokens.size(),
                       true, true) < 0) {
        callOnError(env, "Falha ao transformar a pergunta em tokens.");
        return;
    }
    if (n_prompt >= g_n_ctx - 64) {
        callOnError(env, "Pergunta muito longa para o contexto de 2048 tokens. Apague a conversa e tente uma pergunta mais curta.");
        return;
    }

    // Sampler: same recipe as the Colab training test (temp 0.2 by default).
    llama_sampler * smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(smpl, llama_sampler_init_min_p(0.05f, 1));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_p(0.9f, 1));
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(temperature));
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    const auto t_start = std::chrono::steady_clock::now();
    int n_generated = 0;

    const llama_token * tokens = prompt_tokens.data();
    int n_tokens = (int) prompt_tokens.size();
    llama_pos pos = 0;
    bool first = true;

    while (!g_stop && n_generated < maxTokens) {
        if (first) {
            // Prompt may be longer than one batch: feed it in 512-token chunks.
            int32_t offset = 0;
            while (offset < n_tokens) {
                const int32_t chunk = n_tokens - offset > 512 ? 512 : n_tokens - offset;
                const bool last = (offset + chunk) >= n_tokens;
                llama_batch_ext_clear(g_batch);
                for (int32_t i = 0; i < chunk; ++i) {
                    const int32_t idx = llama_batch_ext_add_token(g_batch, 0, tokens[offset + i]);
                    const llama_pos p = pos + offset + i;
                    llama_batch_ext_set_pos(g_batch, idx, &p);
                }
                llama_batch_ext_set_output_logits(g_batch, chunk - 1, last);
                if (llama_process(g_ctx, LLAMA_PROCESS_TYPE_DECODE, g_batch) != 0) {
                    callOnError(env, "Falha ao processar a pergunta.");
                    llama_sampler_free(smpl);
                    return;
                }
                offset += chunk;
            }
            pos += n_tokens;
            first = false;
        } else {
            batchSetTokens(g_batch, tokens, n_tokens, pos);
            pos += n_tokens;
            if (llama_process(g_ctx, LLAMA_PROCESS_TYPE_DECODE, g_batch) != 0) {
                callOnError(env, "Falha durante a geracao da resposta.");
                llama_sampler_free(smpl);
                return;
            }
        }

        llama_token new_token = llama_sampler_sample(smpl, g_ctx, -1);
        if (llama_vocab_is_eog(g_vocab, new_token)) {
            break;
        }
        char buf[256];
        const int n = llama_token_to_piece(g_vocab, new_token, buf, sizeof(buf), 0, true);
        if (n < 0) {
            callOnError(env, "Falha ao converter o token gerado em texto.");
            llama_sampler_free(smpl);
            return;
        }
        callOnToken(env, std::string(buf, n));
        n_generated++;

        tokens = &new_token;
        n_tokens = 1;

        if (pos + 1 >= g_n_ctx) {
            break; // context full
        }
    }

    llama_sampler_free(smpl);
    const auto t_end = std::chrono::steady_clock::now();
    const double seconds = std::chrono::duration<double>(t_end - t_start).count();
    callOnFinished(env, n_generated, seconds);
}

JNIEXPORT jstring JNICALL
Java_com_natam_meudevcoder_LlamaEngine_nativeLlamaVersion(JNIEnv * env, jobject) {
    return env->NewStringUTF(llama_version());
}

} // extern "C"
