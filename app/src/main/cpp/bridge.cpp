// Ponte JNI minima entre o app Kotlin e um nucleo libretro (Genesis Plus GX).
#include <jni.h>
#include <android/log.h>
#include <dlfcn.h>
#include <stdarg.h>
#include <stdio.h>
#include <string.h>
#include <stdlib.h>
#include <string>
#include <map>
#include <deque>
#include <vector>
#include <mutex>
#include <atomic>
#include <algorithm>
#include "libretro.h"

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "Sonic3Port", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "Sonic3Port", __VA_ARGS__)

namespace {

void *g_lib = nullptr;

void (*p_set_environment)(retro_environment_t) = nullptr;
void (*p_set_video_refresh)(retro_video_refresh_t) = nullptr;
void (*p_set_audio_sample)(retro_audio_sample_t) = nullptr;
void (*p_set_audio_sample_batch)(retro_audio_sample_batch_t) = nullptr;
void (*p_set_input_poll)(retro_input_poll_t) = nullptr;
void (*p_set_input_state)(retro_input_state_t) = nullptr;
void (*p_init)() = nullptr;
void (*p_deinit)() = nullptr;
void (*p_get_system_info)(retro_system_info *) = nullptr;
void (*p_get_av_info)(retro_system_av_info *) = nullptr;
void (*p_set_controller_port_device)(unsigned, unsigned) = nullptr;
void (*p_reset)() = nullptr;
void (*p_run)() = nullptr;
size_t (*p_serialize_size)() = nullptr;
bool (*p_serialize)(void *, size_t) = nullptr;
bool (*p_unserialize)(const void *, size_t) = nullptr;
void (*p_cheat_reset)() = nullptr;
void (*p_cheat_set)(unsigned, bool, const char *) = nullptr;
bool (*p_load_game)(const retro_game_info *) = nullptr;
void (*p_unload_game)() = nullptr;
void *(*p_get_memory_data)(unsigned) = nullptr;
size_t (*p_get_memory_size)(unsigned) = nullptr;

std::string g_system_dir, g_save_dir;
std::map<std::string, std::string> g_vars;
std::mutex g_var_mx;
std::atomic<bool> g_var_dirty{false};

unsigned g_pixfmt = RETRO_PIXEL_FORMAT_RGB565;

std::vector<uint8_t> g_front;  // BGRA (XRGB8888 little endian)
std::mutex g_frame_mx;
int g_fw = 0, g_fh = 0;
bool g_new_frame = false;

std::vector<int16_t> g_audio;
std::mutex g_audio_mx;
double g_rate = 44100.0, g_fps = 60.0;

std::atomic<uint32_t> g_input[2] = {{0}, {0}};

std::vector<uint8_t> g_romdata;
std::string g_rompath;
bool g_game_loaded = false;

// ---- rebobinar: historico em "deltas" (XOR entre estados vizinhos + RLE) ----
// S_0 ... S_n sao os estados guardados (de 3 em 3 quadros). Guardamos S_n inteiro e os deltas
// D_k = S_k xor S_(k-1). Como XOR e simetrico, o mesmo delta serve para ir para tras e para frente.
const int g_rew_interval = 3;
const size_t g_rew_budget = 96u << 20;          // ate 96 MB de historico
std::deque<std::vector<uint8_t>> g_rew_deltas;  // D_1 .. D_n  (D_k = g_rew_deltas[k-1])
size_t g_rew_bytes = 0;
std::vector<uint8_t> g_rew_last;                // S_n (o mais novo)
std::vector<uint8_t> g_rew_cur;                 // estado do cursor (modo rebobinar)
std::vector<uint8_t> g_rew_tmp;
int g_rew_tick = 0, g_rew_cursor = 0;
bool g_rew_on = false, g_rew_active = false;
size_t g_state_size = 0;

void put_varint(std::vector<uint8_t> &o, uint32_t v) {
    while (v >= 0x80) { o.push_back((uint8_t)(v | 0x80)); v >>= 7; }
    o.push_back((uint8_t)v);
}
bool get_varint(const uint8_t *d, size_t n, size_t &p, uint32_t &v) {
    v = 0;
    int sh = 0;
    while (p < n) {
        uint8_t b = d[p++];
        v |= (uint32_t)(b & 0x7F) << sh;
        if (!(b & 0x80)) return true;
        sh += 7;
        if (sh > 28) return false;
    }
    return false;
}

// formato: repete [varint zeros][varint n][n bytes de (a xor b)]
void delta_encode(const uint8_t *a, const uint8_t *b, size_t n, std::vector<uint8_t> &out) {
    out.clear();
    size_t i = 0;
    while (i < n) {
        size_t z = i;
        while (z + 8 <= n) {
            uint64_t x, y;
            memcpy(&x, a + z, 8);
            memcpy(&y, b + z, 8);
            if (x != y) break;
            z += 8;
        }
        while (z < n && a[z] == b[z]) z++;
        size_t l = z;
        while (l < n) {
            if (a[l] != b[l]) { l++; continue; }
            size_t e = l;
            while (e < n && e < l + 8 && a[e] == b[e]) e++;
            if (e - l >= 8 || e == n) break;
            l = e;
        }
        put_varint(out, (uint32_t)(z - i));
        put_varint(out, (uint32_t)(l - z));
        for (size_t k = z; k < l; k++) out.push_back(a[k] ^ b[k]);
        i = l;
    }
}

void delta_apply(uint8_t *cur, size_t n, const std::vector<uint8_t> &d) {
    size_t p = 0, i = 0;
    while (p < d.size()) {
        uint32_t zr, lr;
        if (!get_varint(d.data(), d.size(), p, zr)) return;
        if (!get_varint(d.data(), d.size(), p, lr)) return;
        i += zr;
        if (i + lr > n || p + lr > d.size()) return;
        for (uint32_t k = 0; k < lr; k++) cur[i + k] ^= d[p + k];
        i += lr;
        p += lr;
    }
}

void rew_clear() {
    g_rew_deltas.clear();
    g_rew_bytes = 0;
    g_rew_last.clear();
    g_rew_tick = 0;
    g_rew_cursor = 0;
    g_rew_active = false;
}
void rew_alloc() {
    rew_clear();
    g_state_size = p_serialize_size ? p_serialize_size() : 0;
}
void rew_push() {
    if (g_state_size == 0 || !p_serialize) return;
    g_rew_tmp.resize(g_state_size);
    if (!p_serialize(g_rew_tmp.data(), g_state_size)) return;
    if (g_rew_last.size() != g_state_size) {
        g_rew_last = g_rew_tmp;
        g_rew_deltas.clear();
        g_rew_bytes = 0;
        return;
    }
    std::vector<uint8_t> d;
    delta_encode(g_rew_last.data(), g_rew_tmp.data(), g_state_size, d);
    d.shrink_to_fit();
    g_rew_bytes += d.size();
    g_rew_deltas.push_back(std::move(d));
    g_rew_last.swap(g_rew_tmp);
    while (g_rew_bytes > g_rew_budget && !g_rew_deltas.empty()) {
        g_rew_bytes -= g_rew_deltas.front().size();
        g_rew_deltas.pop_front();
    }
}

// ---- callbacks ----
void log_cb(enum retro_log_level level, const char *fmt, ...) {
    char buf[1024];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof(buf), fmt, ap);
    va_end(ap);
    __android_log_print(level >= RETRO_LOG_WARN ? ANDROID_LOG_WARN : ANDROID_LOG_DEBUG, "GPGX", "%s", buf);
}

bool env_cb(unsigned cmd, void *data) {
    switch (cmd) {
        case RETRO_ENVIRONMENT_GET_CAN_DUPE:
            *(bool *)data = true;
            return true;
        case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT: {
            unsigned f = *(const unsigned *)data;
            if (f == RETRO_PIXEL_FORMAT_XRGB8888 || f == RETRO_PIXEL_FORMAT_RGB565) {
                g_pixfmt = f;
                return true;
            }
            return false;
        }
        case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY:
            *(const char **)data = g_system_dir.c_str();
            return true;
        case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY:
            *(const char **)data = g_save_dir.c_str();
            return true;
        case RETRO_ENVIRONMENT_GET_LOG_INTERFACE:
            ((retro_log_callback *)data)->log = log_cb;
            return true;
        case RETRO_ENVIRONMENT_GET_VARIABLE: {
            auto *v = (retro_variable *)data;
            std::lock_guard<std::mutex> lk(g_var_mx);
            auto it = g_vars.find(v->key);
            if (it == g_vars.end()) {
                // IMPORTANTE: limpar o valor. O nucleo reaproveita a mesma struct e le
                // v->value mesmo quando respondemos false; com valor velho ("auto")
                // ele fazia atoi("auto") = 0 e zerava o volume do FM/PSG (jogo mudo).
                v->value = nullptr;
                return false;
            }
            v->value = it->second.c_str();
            return true;
        }
        case RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE:
            *(bool *)data = g_var_dirty.exchange(false);
            return true;
        case RETRO_ENVIRONMENT_SET_VARIABLES:
        case RETRO_ENVIRONMENT_SET_INPUT_DESCRIPTORS:
        case RETRO_ENVIRONMENT_SET_CONTROLLER_INFO:
        case RETRO_ENVIRONMENT_SET_GEOMETRY:
        case RETRO_ENVIRONMENT_SET_SYSTEM_AV_INFO:
        case RETRO_ENVIRONMENT_SET_PERFORMANCE_LEVEL:
        case RETRO_ENVIRONMENT_SET_SUPPORT_NO_GAME:
            return true;
        case RETRO_ENVIRONMENT_GET_INPUT_BITMASKS:
            return true;
        case RETRO_ENVIRONMENT_GET_AUDIO_VIDEO_ENABLE:
            *(int *)data = 3;  // bit 0 = video, bit 1 = audio
            return true;
        default:
            return false;
    }
}

void video_cb(const void *data, unsigned w, unsigned h, size_t pitch) {
    if (!data || w == 0 || h == 0 || w > 1024 || h > 1024) return;
    std::lock_guard<std::mutex> lk(g_frame_mx);
    g_front.resize((size_t)w * h * 4);
    const uint8_t *src = (const uint8_t *)data;
    uint8_t *dst = g_front.data();
    if (g_pixfmt == RETRO_PIXEL_FORMAT_XRGB8888) {
        for (unsigned y = 0; y < h; y++) memcpy(dst + (size_t)y * w * 4, src + y * pitch, (size_t)w * 4);
    } else {
        for (unsigned y = 0; y < h; y++) {
            const uint16_t *s = (const uint16_t *)(src + y * pitch);
            uint8_t *d = dst + (size_t)y * w * 4;
            for (unsigned x = 0; x < w; x++) {
                uint16_t p = s[x];
                uint8_t r = (p >> 11) & 31, g = (p >> 5) & 63, b = p & 31;
                d[0] = (b << 3) | (b >> 2);  // B
                d[1] = (g << 2) | (g >> 4);  // G
                d[2] = (r << 3) | (r >> 2);  // R
                d[3] = 255;
                d += 4;
            }
        }
    }
    g_fw = (int)w;
    g_fh = (int)h;
    g_new_frame = true;
}

void audio_push(const int16_t *d, size_t frames) {
    std::lock_guard<std::mutex> lk(g_audio_mx);
    g_audio.insert(g_audio.end(), d, d + frames * 2);
    size_t cap = (size_t)(g_rate * 2 * 2);  // ate 2 s
    if (g_audio.size() > cap) g_audio.erase(g_audio.begin(), g_audio.begin() + (g_audio.size() - cap));
}
void audio_sample_cb(int16_t l, int16_t r) {
    int16_t t[2] = {l, r};
    audio_push(t, 1);
}
size_t audio_batch_cb(const int16_t *d, size_t frames) {
    audio_push(d, frames);
    return frames;
}
void input_poll_cb() {}
int16_t input_state_cb(unsigned port, unsigned device, unsigned index, unsigned id) {
    if (port > 1 || device != RETRO_DEVICE_JOYPAD) return 0;
    uint32_t m = g_input[port].load();
    if (id == RETRO_DEVICE_ID_JOYPAD_MASK) return (int16_t)(m & 0xFFFF);
    return id < 16 ? (int16_t)((m >> id) & 1) : 0;
}

#define SYM(var, name) *(void **)(&var) = dlsym(g_lib, name)

std::string jstr(JNIEnv *env, jstring s) {
    const char *c = env->GetStringUTFChars(s, nullptr);
    std::string r(c ? c : "");
    if (c) env->ReleaseStringUTFChars(s, c);
    return r;
}

}  // namespace

extern "C" {

JNIEXPORT jboolean JNICALL Java_com_gustavo_sonic3port_Native_loadCore(JNIEnv *env, jclass, jstring corePath, jstring sysDir, jstring saveDir) {
    g_system_dir = jstr(env, sysDir);
    g_save_dir = jstr(env, saveDir);
    std::string path = jstr(env, corePath);
    g_lib = dlopen(path.c_str(), RTLD_NOW | RTLD_LOCAL);
    if (!g_lib) {
        LOGE("dlopen falhou: %s", dlerror());
        return JNI_FALSE;
    }
    SYM(p_set_environment, "retro_set_environment");
    SYM(p_set_video_refresh, "retro_set_video_refresh");
    SYM(p_set_audio_sample, "retro_set_audio_sample");
    SYM(p_set_audio_sample_batch, "retro_set_audio_sample_batch");
    SYM(p_set_input_poll, "retro_set_input_poll");
    SYM(p_set_input_state, "retro_set_input_state");
    SYM(p_init, "retro_init");
    SYM(p_deinit, "retro_deinit");
    SYM(p_get_system_info, "retro_get_system_info");
    SYM(p_get_av_info, "retro_get_system_av_info");
    SYM(p_set_controller_port_device, "retro_set_controller_port_device");
    SYM(p_reset, "retro_reset");
    SYM(p_run, "retro_run");
    SYM(p_serialize_size, "retro_serialize_size");
    SYM(p_serialize, "retro_serialize");
    SYM(p_unserialize, "retro_unserialize");
    SYM(p_cheat_reset, "retro_cheat_reset");
    SYM(p_cheat_set, "retro_cheat_set");
    SYM(p_load_game, "retro_load_game");
    SYM(p_unload_game, "retro_unload_game");
    SYM(p_get_memory_data, "retro_get_memory_data");
    SYM(p_get_memory_size, "retro_get_memory_size");
    if (!p_set_environment || !p_init || !p_run || !p_load_game || !p_get_av_info || !p_serialize_size) {
        LOGE("nucleo sem simbolos retro_* obrigatorios");
        return JNI_FALSE;
    }
    p_set_environment(env_cb);
    p_set_video_refresh(video_cb);
    p_set_audio_sample(audio_sample_cb);
    p_set_audio_sample_batch(audio_batch_cb);
    p_set_input_poll(input_poll_cb);
    p_set_input_state(input_state_cb);
    p_init();
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL Java_com_gustavo_sonic3port_Native_loadGame(JNIEnv *env, jclass, jstring romPath) {
    g_rompath = jstr(env, romPath);
    retro_system_info info;
    memset(&info, 0, sizeof(info));
    p_get_system_info(&info);
    retro_game_info gi;
    memset(&gi, 0, sizeof(gi));
    gi.path = g_rompath.c_str();
    if (!info.need_fullpath) {
        FILE *f = fopen(g_rompath.c_str(), "rb");
        if (!f) return JNI_FALSE;
        fseek(f, 0, SEEK_END);
        long sz = ftell(f);
        fseek(f, 0, SEEK_SET);
        g_romdata.resize(sz > 0 ? (size_t)sz : 0);
        size_t rd = g_romdata.empty() ? 0 : fread(g_romdata.data(), 1, g_romdata.size(), f);
        fclose(f);
        if (rd != g_romdata.size() || g_romdata.empty()) return JNI_FALSE;
        gi.data = g_romdata.data();
        gi.size = g_romdata.size();
    }
    if (!p_load_game(&gi)) {
        LOGE("retro_load_game falhou");
        return JNI_FALSE;
    }
    g_game_loaded = true;
    retro_system_av_info av;
    memset(&av, 0, sizeof(av));
    p_get_av_info(&av);
    g_fps = av.timing.fps > 1 ? av.timing.fps : 60.0;
    g_rate = av.timing.sample_rate > 1000 ? av.timing.sample_rate : 44100.0;
    rew_alloc();
    return JNI_TRUE;
}

JNIEXPORT jdoubleArray JNICALL Java_com_gustavo_sonic3port_Native_avInfo(JNIEnv *env, jclass) {
    retro_system_av_info av;
    memset(&av, 0, sizeof(av));
    p_get_av_info(&av);
    jdouble v[4] = {g_fps, g_rate, (double)av.geometry.base_width, (double)av.geometry.base_height};
    jdoubleArray arr = env->NewDoubleArray(4);
    env->SetDoubleArrayRegion(arr, 0, 4, v);
    return arr;
}

JNIEXPORT void JNICALL Java_com_gustavo_sonic3port_Native_runFrame(JNIEnv *, jclass) {
    if (!g_game_loaded || g_rew_active) return;
    if (g_rew_on && ++g_rew_tick >= g_rew_interval) {
        g_rew_tick = 0;
        rew_push();
    }
    p_run();
}

JNIEXPORT void JNICALL Java_com_gustavo_sonic3port_Native_setRewind(JNIEnv *, jclass, jboolean on) {
    g_rew_on = on;
    rew_clear();
}

// Entra no modo rebobinar. Devolve quantos passos para tras existem (ou -1 se nao ha nada).
JNIEXPORT jint JNICALL Java_com_gustavo_sonic3port_Native_rewindBegin(JNIEnv *, jclass) {
    if (!g_game_loaded || !g_rew_on || g_rew_last.empty()) return -1;
    rew_push();  // o "agora" vira o ponto mais novo da linha do tempo
    if (g_rew_deltas.empty()) return -1;
    g_rew_cur = g_rew_last;
    g_rew_cursor = (int)g_rew_deltas.size();
    g_rew_active = true;
    return g_rew_cursor;
}

// Vai para o ponto idx (0 = mais antigo ... n = agora), mostra a imagem e devolve o ponto real.
JNIEXPORT jint JNICALL Java_com_gustavo_sonic3port_Native_rewindSeek(JNIEnv *, jclass, jint idx) {
    if (!g_rew_active) return -1;
    int n = (int)g_rew_deltas.size();
    if (idx < 0) idx = 0;
    if (idx > n) idx = n;
    bool moved = false;
    while (g_rew_cursor > idx) { delta_apply(g_rew_cur.data(), g_state_size, g_rew_deltas[g_rew_cursor - 1]); g_rew_cursor--; moved = true; }
    while (g_rew_cursor < idx) { delta_apply(g_rew_cur.data(), g_state_size, g_rew_deltas[g_rew_cursor]); g_rew_cursor++; moved = true; }
    if (moved || true) {
        p_unserialize(g_rew_cur.data(), g_state_size);
        p_run();  // so para desenhar a imagem desse ponto
    }
    return g_rew_cursor;
}

// Sai do modo rebobinar continuando a jogar a partir do ponto atual (o "futuro" e descartado).
JNIEXPORT void JNICALL Java_com_gustavo_sonic3port_Native_rewindEnd(JNIEnv *, jclass) {
    if (!g_rew_active) return;
    p_unserialize(g_rew_cur.data(), g_state_size);
    while ((int)g_rew_deltas.size() > g_rew_cursor) {
        g_rew_bytes -= g_rew_deltas.back().size();
        g_rew_deltas.pop_back();
    }
    g_rew_last = g_rew_cur;
    g_rew_active = false;
    g_rew_tick = 0;
}

JNIEXPORT jint JNICALL Java_com_gustavo_sonic3port_Native_getFrame(JNIEnv *env, jclass, jobject buf, jboolean peek) {
    std::lock_guard<std::mutex> lk(g_frame_mx);
    if (g_fw == 0 || g_fh == 0) return 0;
    if (!peek && !g_new_frame) return 0;
    void *dst = env->GetDirectBufferAddress(buf);
    jlong cap = env->GetDirectBufferCapacity(buf);
    size_t need = (size_t)g_fw * g_fh * 4;
    if (!dst || (size_t)cap < need || g_front.size() < need) return 0;
    memcpy(dst, g_front.data(), need);
    if (!peek) g_new_frame = false;
    return (g_fw << 16) | g_fh;
}

JNIEXPORT jint JNICALL Java_com_gustavo_sonic3port_Native_readAudio(JNIEnv *env, jclass, jshortArray out) {
    std::lock_guard<std::mutex> lk(g_audio_mx);
    jsize cap = env->GetArrayLength(out);
    jsize n = (jsize)std::min<size_t>((size_t)cap & ~(size_t)1, g_audio.size());
    if (n > 0) {
        env->SetShortArrayRegion(out, 0, n, g_audio.data());
        g_audio.erase(g_audio.begin(), g_audio.begin() + n);
    }
    return n;
}

JNIEXPORT void JNICALL Java_com_gustavo_sonic3port_Native_clearAudio(JNIEnv *, jclass) {
    std::lock_guard<std::mutex> lk(g_audio_mx);
    g_audio.clear();
}

JNIEXPORT void JNICALL Java_com_gustavo_sonic3port_Native_setInput(JNIEnv *, jclass, jint port, jint mask) {
    if (port >= 0 && port < 2) g_input[port].store((uint32_t)mask);
}

JNIEXPORT jbyteArray JNICALL Java_com_gustavo_sonic3port_Native_serialize(JNIEnv *env, jclass) {
    if (!g_game_loaded) return nullptr;
    size_t sz = p_serialize_size();
    if (sz == 0) return nullptr;
    std::vector<uint8_t> tmp(sz);
    if (!p_serialize(tmp.data(), sz)) return nullptr;
    jbyteArray arr = env->NewByteArray((jsize)sz);
    env->SetByteArrayRegion(arr, 0, (jsize)sz, (const jbyte *)tmp.data());
    return arr;
}

JNIEXPORT jboolean JNICALL Java_com_gustavo_sonic3port_Native_unserialize(JNIEnv *env, jclass, jbyteArray data) {
    if (!g_game_loaded) return JNI_FALSE;
    jsize n = env->GetArrayLength(data);
    std::vector<uint8_t> tmp((size_t)n);
    env->GetByteArrayRegion(data, 0, n, (jbyte *)tmp.data());
    return p_unserialize(tmp.data(), tmp.size()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jbyteArray JNICALL Java_com_gustavo_sonic3port_Native_saveRam(JNIEnv *env, jclass) {
    if (!g_game_loaded || !p_get_memory_data || !p_get_memory_size) return nullptr;
    void *d = p_get_memory_data(RETRO_MEMORY_SAVE_RAM);
    size_t sz = p_get_memory_size(RETRO_MEMORY_SAVE_RAM);
    if (!d || sz == 0) return nullptr;
    jbyteArray arr = env->NewByteArray((jsize)sz);
    env->SetByteArrayRegion(arr, 0, (jsize)sz, (const jbyte *)d);
    return arr;
}

JNIEXPORT void JNICALL Java_com_gustavo_sonic3port_Native_loadSaveRam(JNIEnv *env, jclass, jbyteArray data) {
    if (!g_game_loaded || !p_get_memory_data || !p_get_memory_size) return;
    void *d = p_get_memory_data(RETRO_MEMORY_SAVE_RAM);
    size_t sz = p_get_memory_size(RETRO_MEMORY_SAVE_RAM);
    if (!d || sz == 0) return;
    jsize n = env->GetArrayLength(data);
    size_t cnt = std::min<size_t>(sz, (size_t)n);
    env->GetByteArrayRegion(data, 0, (jsize)cnt, (jbyte *)d);
}

JNIEXPORT void JNICALL Java_com_gustavo_sonic3port_Native_setOption(JNIEnv *env, jclass, jstring key, jstring value) {
    std::lock_guard<std::mutex> lk(g_var_mx);
    g_vars[jstr(env, key)] = jstr(env, value);
    g_var_dirty.store(true);
}

JNIEXPORT void JNICALL Java_com_gustavo_sonic3port_Native_setControllerDevice(JNIEnv *, jclass, jint port, jint device) {
    if (p_set_controller_port_device) p_set_controller_port_device((unsigned)port, (unsigned)device);
}

JNIEXPORT void JNICALL Java_com_gustavo_sonic3port_Native_cheatReset(JNIEnv *, jclass) {
    if (p_cheat_reset) p_cheat_reset();
}

JNIEXPORT void JNICALL Java_com_gustavo_sonic3port_Native_cheatSet(JNIEnv *env, jclass, jint index, jboolean enabled, jstring code) {
    if (p_cheat_set) p_cheat_set((unsigned)index, enabled == JNI_TRUE, jstr(env, code).c_str());
}

JNIEXPORT void JNICALL Java_com_gustavo_sonic3port_Native_reset(JNIEnv *, jclass) {
    if (g_game_loaded && p_reset) p_reset();
}

JNIEXPORT void JNICALL Java_com_gustavo_sonic3port_Native_shutdown(JNIEnv *, jclass) {
    if (g_game_loaded && p_unload_game) p_unload_game();
    g_game_loaded = false;
    if (p_deinit) p_deinit();
    rew_clear();
    {
        std::lock_guard<std::mutex> lk(g_frame_mx);
        g_fw = g_fh = 0;
        g_new_frame = false;
    }
    std::lock_guard<std::mutex> lk(g_audio_mx);
    g_audio.clear();
}

}  // extern "C"
