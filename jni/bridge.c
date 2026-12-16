#include <jni.h>
#include <android/log.h>
#include <dlfcn.h>
#include <string.h>
#include <stdlib.h>
#include <stdint.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdbool.h>

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "TamaBridge", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "TamaBridge", __VA_ARGS__)

/* --- minimal libretro types --- */
#define RETRO_DEVICE_JOYPAD 1
#define RETRO_ENVIRONMENT_SET_PIXEL_FORMAT 10
#define RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY 9
#define RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY 31
#define RETRO_ENVIRONMENT_GET_LOG_INTERFACE 27
#define RETRO_ENVIRONMENT_SET_INPUT_DESCRIPTORS 11
#define RETRO_ENVIRONMENT_GET_VARIABLE 15
#define RETRO_ENVIRONMENT_SET_VARIABLES 16
#define RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE 17
#define RETRO_ENVIRONMENT_SET_SUPPORT_NO_GAME 18
#define RETRO_ENVIRONMENT_GET_CAN_DUPE 3
#define RETRO_ENVIRONMENT_SET_PERFORMANCE_LEVEL 8
#define RETRO_ENVIRONMENT_GET_LANGUAGE 39
#define RETRO_ENVIRONMENT_SET_GEOMETRY 37
#define RETRO_ENVIRONMENT_SET_FRAME_TIME_CALLBACK 21
#define RETRO_ENVIRONMENT_GET_AUDIO_VIDEO_ENABLE 47
#define RETRO_ENVIRONMENT_SET_MEMORY_MAPS 36

enum retro_pixel_format { RETRO_PIXEL_FORMAT_0RGB1555=0, RETRO_PIXEL_FORMAT_XRGB8888=1, RETRO_PIXEL_FORMAT_RGB565=2 };

struct retro_game_info { const char *path; const void *data; size_t size; const char *meta; };
struct retro_system_av_info { struct { unsigned base_width; unsigned base_height; unsigned max_width; unsigned max_height; float aspect_ratio; } geometry; struct { double fps; double sample_rate; } timing; };
struct retro_log_callback { void (*log)(int level, const char *fmt, ...); };
struct retro_variable { const char *key; const char *value; };
struct retro_input_descriptor { unsigned port; unsigned device; unsigned index; unsigned id; const char *description; };

typedef void (*retro_set_environment_t)(bool (*)(unsigned, void*));
typedef void (*retro_set_video_refresh_t)(void (*)(const void*, unsigned, unsigned, size_t));
typedef void (*retro_set_audio_sample_t)(void (*)(int16_t,int16_t));
typedef void (*retro_set_audio_sample_batch_t)(size_t (*)(const int16_t*, size_t));
typedef void (*retro_set_input_poll_t)(void (*)(void));
typedef void (*retro_set_input_state_t)(int16_t (*)(unsigned,unsigned,unsigned,unsigned));
typedef void (*retro_init_t)(void);
typedef void (*retro_deinit_t)(void);
typedef bool (*retro_load_game_t)(const struct retro_game_info*);
typedef void (*retro_unload_game_t)(void);
typedef void (*retro_run_t)(void);
typedef void (*retro_get_system_av_info_t)(struct retro_system_av_info*);
typedef size_t (*retro_serialize_size_t)(void);
typedef bool (*retro_serialize_t)(void*, size_t);
typedef bool (*retro_unserialize_t)(const void*, size_t);
typedef void* (*retro_get_memory_data_t)(unsigned);
typedef size_t (*retro_get_memory_size_t)(unsigned);

static void *core_handle = NULL;
static retro_init_t fn_init;
static retro_deinit_t fn_deinit;
static retro_load_game_t fn_load_game;
static retro_unload_game_t fn_unload_game;
static retro_run_t fn_run;
static retro_get_system_av_info_t fn_get_av;
static retro_serialize_size_t fn_ser_size;
static retro_serialize_t fn_serialize;
static retro_unserialize_t fn_unserialize;
static retro_get_memory_data_t fn_get_mem_data;
static retro_get_memory_size_t fn_get_mem_size;

static retro_set_environment_t fn_set_env;
static retro_set_video_refresh_t fn_set_video;
static retro_set_audio_sample_t fn_set_audio;
static retro_set_audio_sample_batch_t fn_set_audio_batch;
static retro_set_input_poll_t fn_set_input_poll;
static retro_set_input_state_t fn_set_input_state;

static int16_t joy[16];
static uint32_t *frame_buf = NULL;
static unsigned fb_w = 0, fb_h = 0;
static unsigned fb_pitch_px = 0;
static enum retro_pixel_format pixfmt = RETRO_PIXEL_FORMAT_XRGB8888;
static char system_dir[1024];
static char save_dir[1024];
static volatile int frame_ready = 0;
static int opt_uart = 0;
static int opt_lcd_ghosting = 0;
static int opt_pixel_snap = 1;
static int opt_lcd_opacity = 100;
static int opt_screen_scale = 1;

static char uart_log[8192];
static volatile int uart_log_len = 0;
static void core_log(int level, const char *fmt, ...) {
    va_list va; va_start(va, fmt);
    __android_log_vprint(level == 0 ? ANDROID_LOG_DEBUG : (level==1?ANDROID_LOG_INFO:(level==2?ANDROID_LOG_WARN:ANDROID_LOG_ERROR)), "TamaCore", fmt, va);
    va_end(va);
    if (opt_uart) {
        char buf[512];
        va_list va2; va_start(va2, fmt);
        vsnprintf(buf, sizeof(buf), fmt, va2);
        va_end(va2);
        int n = (int)strlen(buf);
        if (n > 0) {
            int pos = uart_log_len;
            if (pos + n + 2 > (int)sizeof(uart_log)) { pos = 0; uart_log_len = 0; } /* wrap */
            memcpy(uart_log + pos, buf, n);
            pos += n;
            if (pos < (int)sizeof(uart_log)-1) { uart_log[pos++] = '\n'; }
            uart_log[pos] = 0;
            uart_log_len = pos;
        }
    }
}
static struct retro_log_callback log_cb = { core_log };

static bool environment_cb(unsigned cmd, void *data) {
    switch (cmd) {
        case RETRO_ENVIRONMENT_GET_LOG_INTERFACE:
            if (data) ((struct retro_log_callback*)data)->log = core_log;
            return true;
        case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT:
            if (data) { pixfmt = *(enum retro_pixel_format*)data; LOGI("pixel format=%d", pixfmt); }
            return true;
        case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY:
            if (data) { *(const char**)data = system_dir; return true; }
            return false;
        case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY:
            if (data) { *(const char**)data = save_dir; return true; }
            return false;
        case RETRO_ENVIRONMENT_GET_CAN_DUPE: if (data) *(bool*)data = true; return true;
        case RETRO_ENVIRONMENT_SET_SUPPORT_NO_GAME: return false;
        case RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE: if (data) *(bool*)data = false; return true;
        case RETRO_ENVIRONMENT_GET_VARIABLE: {
            struct retro_variable *v = (struct retro_variable*)data;
            if (!v || !v->key) return false;
            static char scale_buf[16], op_buf[16], ghost_buf[16], snap_buf[16], uart_buf[16];
            if (strcmp(v->key, "tamagotchi_screen_scale")==0) { snprintf(scale_buf,sizeof(scale_buf),"%d",opt_screen_scale); v->value = scale_buf; return true; }
            if (strcmp(v->key, "tamagotchi_lcd_opacity")==0) { snprintf(op_buf,sizeof(op_buf),"%d",opt_lcd_opacity); v->value = op_buf; return true; }
            if (strcmp(v->key, "tamagotchi_lcd_ghosting")==0) { snprintf(ghost_buf,sizeof(ghost_buf),"%d",opt_lcd_ghosting); v->value = ghost_buf; return true; }
            if (strcmp(v->key, "tamagotchi_pixel_snap")==0) { snprintf(snap_buf,sizeof(snap_buf),"%d",opt_pixel_snap); v->value = snap_buf; return true; }
            if (strcmp(v->key, "tamagotchi_uart")==0 || strcmp(v->key, "tamagotchi_uart_enable")==0) { snprintf(uart_buf,sizeof(uart_buf),"%s",opt_uart?"enabled":"disabled"); v->value = uart_buf; return true; }
            return false;
        }
        case RETRO_ENVIRONMENT_SET_VARIABLES:
        case RETRO_ENVIRONMENT_SET_INPUT_DESCRIPTORS:
        case RETRO_ENVIRONMENT_SET_PERFORMANCE_LEVEL:
        case RETRO_ENVIRONMENT_SET_FRAME_TIME_CALLBACK:
        case RETRO_ENVIRONMENT_SET_GEOMETRY:
        case RETRO_ENVIRONMENT_SET_MEMORY_MAPS:
            return true;
        case RETRO_ENVIRONMENT_GET_LANGUAGE:
            if (data) *(int*)data = 0; return true;
        case RETRO_ENVIRONMENT_GET_AUDIO_VIDEO_ENABLE:
            if (data) *(int*)data = 1 | 2; return true; /* video+audio enabled but we drop audio */
        default:
            return false;
    }
}

static void video_cb(const void *data, unsigned width, unsigned height, size_t pitch) {
    if (!data || width == 0 || height == 0) return;
    size_t need = width * height;
    if (!frame_buf || fb_w != width || fb_h != height) {
        free(frame_buf);
        frame_buf = (uint32_t*)malloc(need * sizeof(uint32_t));
        fb_w = width; fb_h = height;
    }
    if (!frame_buf) return;
    fb_pitch_px = (unsigned)(pitch / ((pixfmt == RETRO_PIXEL_FORMAT_XRGB8888) ? 4 : 2));
    if (pixfmt == RETRO_PIXEL_FORMAT_XRGB8888) {
        const uint32_t *src = (const uint32_t*)data;
        for (unsigned y=0; y<height; y++) {
            const uint32_t *row = src + y * fb_pitch_px;
            uint32_t *dst = frame_buf + y * width;
            for (unsigned x=0; x<width; x++) {
                uint32_t p = row[x];
                /* XRGB8888 -> ARGB8888 (alpha full) */
                dst[x] = 0xFF000000u | (p & 0x00FFFFFFu);
            }
        }
    } else if (pixfmt == RETRO_PIXEL_FORMAT_RGB565) {
        const uint16_t *src = (const uint16_t*)data;
        for (unsigned y=0; y<height; y++) {
            const uint16_t *row = src + y * fb_pitch_px;
            uint32_t *dst = frame_buf + y * width;
            for (unsigned x=0; x<width; x++) {
                uint16_t p = row[x];
                uint32_t r = (p >> 11) & 0x1F; r = (r << 3) | (r >> 2);
                uint32_t g = (p >> 5) & 0x3F;  g = (g << 2) | (g >> 4);
                uint32_t b = p & 0x1F;         b = (b << 3) | (b >> 2);
                dst[x] = 0xFF000000u | (r<<16) | (g<<8) | b;
            }
        }
    } else { /* 0RGB1555 */
        const uint16_t *src = (const uint16_t*)data;
        for (unsigned y=0; y<height; y++) {
            const uint16_t *row = src + y * fb_pitch_px;
            uint32_t *dst = frame_buf + y * width;
            for (unsigned x=0; x<width; x++) {
                uint16_t p = row[x];
                uint32_t r = (p >> 10) & 0x1F; r = (r << 3) | (r >> 2);
                uint32_t g = (p >> 5) & 0x1F;  g = (g << 3) | (g >> 2);
                uint32_t b = p & 0x1F;         b = (b << 3) | (b >> 2);
                dst[x] = 0xFF000000u | (r<<16) | (g<<8) | b;
            }
        }
    }
    frame_ready = 1;
}

#define AUDIO_BUF_SAMPLES (48000 * 2 * 2) /* 2 sec stereo */
static int16_t audio_buf[AUDIO_BUF_SAMPLES];
static volatile int audio_w = 0;
static volatile int audio_r = 0;
static double core_fps = 60.0;
static double core_sample_rate = 48000.0;

static void audio_push(const int16_t *d, size_t frames) {
    size_t n = frames * 2;
    for (size_t i = 0; i < n; i++) {
        int next = (audio_w + 1) % AUDIO_BUF_SAMPLES;
        if (next == audio_r) break; /* full */
        audio_buf[audio_w] = d[i];
        audio_w = next;
    }
}
static void audio_cb(int16_t l, int16_t r) { int16_t t[2] = {l, r}; audio_push(t, 1); }
static size_t audio_batch_cb(const int16_t *d, size_t frames) { audio_push(d, frames); return frames; }
static void input_poll_cb(void) { }
static int16_t input_state_cb(unsigned port, unsigned device, unsigned index, unsigned id) {
    if (port != 0 || device != RETRO_DEVICE_JOYPAD) return 0;
    if (id < 16) return joy[id];
    return 0;
}

static void *sym(void *h, const char *name) { void *p = dlsym(h, name); if (!p) LOGE("missing symbol %s", name); return p; }

static jstring make_jstring(JNIEnv *env, const char *s) { return (*env)->NewStringUTF(env, s ? s : ""); }

JNIEXPORT jstring JNICALL Java_com_tama_pocket_NativeBridge_nativeInit(JNIEnv *env, jclass cls, jstring jCore, jstring jRom, jstring jSys, jstring jSave) {
    const char *core = (*env)->GetStringUTFChars(env, jCore, 0);
    const char *rom  = (*env)->GetStringUTFChars(env, jRom, 0);
    const char *sys  = (*env)->GetStringUTFChars(env, jSys, 0);
    const char *sav  = (*env)->GetStringUTFChars(env, jSave, 0);
    strncpy(system_dir, sys, sizeof(system_dir)-1); system_dir[sizeof(system_dir)-1]=0;
    strncpy(save_dir,  sav, sizeof(save_dir)-1);  save_dir[sizeof(save_dir)-1]=0;

    core_handle = dlopen(core, RTLD_NOW | RTLD_LOCAL);
    if (!core_handle) {
        char msg[1024]; snprintf(msg, sizeof(msg), "dlopen failed: %s", dlerror());
        LOGE("%s", msg);
        (*env)->ReleaseStringUTFChars(env, jCore, core);
        (*env)->ReleaseStringUTFChars(env, jRom, rom);
        (*env)->ReleaseStringUTFChars(env, jSys, sys);
        (*env)->ReleaseStringUTFChars(env, jSave, sav);
        return make_jstring(env, msg);
    }

    fn_set_env = (retro_set_environment_t)sym(core_handle, "retro_set_environment");
    fn_set_video = (retro_set_video_refresh_t)sym(core_handle, "retro_set_video_refresh");
    fn_set_audio = (retro_set_audio_sample_t)sym(core_handle, "retro_set_audio_sample");
    fn_set_audio_batch = (retro_set_audio_sample_batch_t)sym(core_handle, "retro_set_audio_sample_batch");
    fn_set_input_poll = (retro_set_input_poll_t)sym(core_handle, "retro_set_input_poll");
    fn_set_input_state = (retro_set_input_state_t)sym(core_handle, "retro_set_input_state");
    fn_init = (retro_init_t)sym(core_handle, "retro_init");
    fn_deinit = (retro_deinit_t)sym(core_handle, "retro_deinit");
    fn_load_game = (retro_load_game_t)sym(core_handle, "retro_load_game");
    fn_unload_game = (retro_unload_game_t)sym(core_handle, "retro_unload_game");
    fn_run = (retro_run_t)sym(core_handle, "retro_run");
    fn_get_av = (retro_get_system_av_info_t)sym(core_handle, "retro_get_system_av_info");
    fn_ser_size = (retro_serialize_size_t)sym(core_handle, "retro_serialize_size");
    fn_serialize = (retro_serialize_t)sym(core_handle, "retro_serialize");
    fn_unserialize = (retro_unserialize_t)sym(core_handle, "retro_unserialize");
    fn_get_mem_data = (retro_get_memory_data_t)sym(core_handle, "retro_get_memory_data");
    fn_get_mem_size = (retro_get_memory_size_t)sym(core_handle, "retro_get_memory_size");

    if (!fn_set_env||!fn_set_video||!fn_set_audio||!fn_set_audio_batch||!fn_set_input_poll||!fn_set_input_state||!fn_init||!fn_load_game||!fn_run) {
        (*env)->ReleaseStringUTFChars(env, jCore, core); (*env)->ReleaseStringUTFChars(env, jRom, rom);
        (*env)->ReleaseStringUTFChars(env, jSys, sys); (*env)->ReleaseStringUTFChars(env, jSave, sav);
        return make_jstring(env, "missing required symbols");
    }

    fn_set_env(environment_cb);
    fn_set_video(video_cb);
    fn_set_audio(audio_cb);
    fn_set_audio_batch(audio_batch_cb);
    fn_set_input_poll(input_poll_cb);
    fn_set_input_state(input_state_cb);
    fn_init();

    /* read rom file */
    FILE *f = fopen(rom, "rb");
    if (!f) {
        char msg[1024]; snprintf(msg, sizeof(msg), "cannot open rom: %s", rom);
        (*env)->ReleaseStringUTFChars(env, jCore, core); (*env)->ReleaseStringUTFChars(env, jRom, rom);
        (*env)->ReleaseStringUTFChars(env, jSys, sys); (*env)->ReleaseStringUTFChars(env, jSave, sav);
        return make_jstring(env, msg);
    }
    fseek(f, 0, SEEK_END); long sz = ftell(f); fseek(f, 0, SEEK_SET);
    void *buf = malloc(sz);
    if (!buf) { fclose(f); return make_jstring(env, "oom rom"); }
    fread(buf, 1, sz, f); fclose(f);

    struct retro_game_info gi; memset(&gi,0,sizeof(gi));
    gi.path = rom; gi.data = buf; gi.size = (size_t)sz;
    bool ok = fn_load_game(&gi);
    /* keep buf alive? some cores need it; safer to keep */
    static void *rom_buf_keep = NULL;
    if (rom_buf_keep) free(rom_buf_keep);
    rom_buf_keep = buf;
    audio_w = 0; audio_r = 0;

    struct retro_system_av_info av; memset(&av,0,sizeof(av));
    if (fn_get_av) fn_get_av(&av);
    if (av.timing.fps > 1.0) core_fps = av.timing.fps;
    if (av.timing.sample_rate > 1.0) core_sample_rate = av.timing.sample_rate;
    LOGI("load_game=%d size=%ld av=%ux%u fps=%.2f sr=%.0f", ok, sz, av.geometry.base_width, av.geometry.base_height, av.timing.fps, av.timing.sample_rate);

    (*env)->ReleaseStringUTFChars(env, jCore, core); (*env)->ReleaseStringUTFChars(env, jRom, rom);
    (*env)->ReleaseStringUTFChars(env, jSys, sys); (*env)->ReleaseStringUTFChars(env, jSave, sav);
    if (!ok) return make_jstring(env, "retro_load_game failed");
    return make_jstring(env, "ok");
}

JNIEXPORT void JNICALL Java_com_tama_pocket_NativeBridge_nativeRun(JNIEnv *env, jclass cls) {
    if (fn_run && core_handle) fn_run();
}

JNIEXPORT void JNICALL Java_com_tama_pocket_NativeBridge_nativeSetButton(JNIEnv *env, jclass cls, jint id, jboolean pressed) {
    if (id >= 0 && id < 16) joy[id] = pressed ? 1 : 0;
}

JNIEXPORT jintArray JNICALL Java_com_tama_pocket_NativeBridge_nativeFrame(JNIEnv *env, jclass cls) {
    if (!frame_buf || fb_w == 0 || fb_h == 0) return NULL;
    jintArray arr = (*env)->NewIntArray(env, (jsize)(fb_w * fb_h + 2));
    if (!arr) return NULL;
    jint meta[2]; meta[0] = (jint)fb_w; meta[1] = (jint)fb_h;
    (*env)->SetIntArrayRegion(env, arr, 0, 2, meta);
    (*env)->SetIntArrayRegion(env, arr, 2, (jsize)(fb_w * fb_h), (const jint*)frame_buf);
    return arr;
}

JNIEXPORT jboolean JNICALL Java_com_tama_pocket_NativeBridge_nativeSaveState(JNIEnv *env, jclass cls, jstring jPath) {
    if (!fn_ser_size || !fn_serialize) return JNI_FALSE;
    size_t sz = fn_ser_size(); if (sz == 0) return JNI_FALSE;
    void *buf = malloc(sz); if (!buf) return JNI_FALSE;
    if (!fn_serialize(buf, sz)) { free(buf); return JNI_FALSE; }
    const char *path = (*env)->GetStringUTFChars(env, jPath, 0);
    FILE *f = fopen(path, "wb");
    if (!f) { (*env)->ReleaseStringUTFChars(env, jPath, path); free(buf); return JNI_FALSE; }
    fwrite(buf, 1, sz, f); fclose(f);
    (*env)->ReleaseStringUTFChars(env, jPath, path); free(buf);
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL Java_com_tama_pocket_NativeBridge_nativeLoadState(JNIEnv *env, jclass cls, jstring jPath) {
    if (!fn_unserialize) return JNI_FALSE;
    const char *path = (*env)->GetStringUTFChars(env, jPath, 0);
    FILE *f = fopen(path, "rb");
    if (!f) { (*env)->ReleaseStringUTFChars(env, jPath, path); return JNI_FALSE; }
    fseek(f,0,SEEK_END); long sz = ftell(f); fseek(f,0,SEEK_SET);
    void *buf = malloc(sz); if (!buf) { fclose(f); (*env)->ReleaseStringUTFChars(env, jPath, path); return JNI_FALSE; }
    fread(buf,1,sz,f); fclose(f);
    bool ok = fn_unserialize(buf, sz);
    free(buf); (*env)->ReleaseStringUTFChars(env, jPath, path);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_com_tama_pocket_NativeBridge_nativeSaveRam(JNIEnv *env, jclass cls, jstring jPath) {
    if (!fn_get_mem_data || !fn_get_mem_size) return JNI_FALSE;
    void *data = fn_get_mem_data(0); /* RETRO_MEMORY_SAVE_RAM */
    size_t sz = fn_get_mem_size(0);
    if (!data || sz == 0) return JNI_FALSE;
    const char *path = (*env)->GetStringUTFChars(env, jPath, 0);
    FILE *f = fopen(path, "wb");
    if (!f) { (*env)->ReleaseStringUTFChars(env, jPath, path); return JNI_FALSE; }
    fwrite(data,1,sz,f); fclose(f);
    (*env)->ReleaseStringUTFChars(env, jPath, path);
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL Java_com_tama_pocket_NativeBridge_nativeLoadRam(JNIEnv *env, jclass cls, jstring jPath) {
    if (!fn_get_mem_data || !fn_get_mem_size) return JNI_FALSE;
    void *data = fn_get_mem_data(0);
    size_t sz = fn_get_mem_size(0);
    if (!data || sz == 0) return JNI_FALSE;
    const char *path = (*env)->GetStringUTFChars(env, jPath, 0);
    FILE *f = fopen(path, "rb");
    if (!f) { (*env)->ReleaseStringUTFChars(env, jPath, path); return JNI_FALSE; }
    fread(data,1,sz,f); fclose(f);
    (*env)->ReleaseStringUTFChars(env, jPath, path);
    return JNI_TRUE;
}

JNIEXPORT jint JNICALL Java_com_tama_pocket_NativeBridge_nativeFbWidth(JNIEnv *env, jclass cls){ return (jint)fb_w; }
JNIEXPORT jint JNICALL Java_com_tama_pocket_NativeBridge_nativeFbHeight(JNIEnv *env, jclass cls){ return (jint)fb_h; }
JNIEXPORT void JNICALL Java_com_tama_pocket_NativeBridge_nativeClose(JNIEnv *env, jclass cls){
    if (fn_unload_game) { fn_unload_game(); }
    if (fn_deinit) { fn_deinit(); }
    fn_run = NULL;
    fn_get_av = NULL;
    fn_serialize = NULL; fn_unserialize = NULL; fn_ser_size = NULL;
    fn_get_mem_data = NULL; fn_get_mem_size = NULL;
    fn_load_game = NULL; fn_unload_game = NULL; fn_deinit = NULL; fn_init = NULL;
    fn_set_env=NULL; fn_set_video=NULL; fn_set_audio=NULL; fn_set_audio_batch=NULL; fn_set_input_poll=NULL; fn_set_input_state=NULL;
    if (core_handle) { dlclose(core_handle); core_handle = NULL; }
    audio_w = 0; audio_r = 0;
}

JNIEXPORT jint JNICALL Java_com_tama_pocket_NativeBridge_nativePullAudio(JNIEnv *env, jclass cls, jshortArray out) {
    if (!out) return 0;
    jsize cap = (*env)->GetArrayLength(env, out);
    if (cap <= 0) return 0;
    int avail = audio_w - audio_r;
    if (avail < 0) avail += AUDIO_BUF_SAMPLES;
    if (avail <= 0) return 0;
    if (avail > cap) avail = cap;
    /* copy in chunks (ring) */
    jshort tmp[4096];
    int total = 0;
    while (total < avail) {
        int chunk = avail - total; if (chunk > 4096) chunk = 4096;
        for (int i=0;i<chunk;i++) { tmp[i] = audio_buf[audio_r]; audio_r = (audio_r + 1) % AUDIO_BUF_SAMPLES; }
        (*env)->SetShortArrayRegion(env, out, total, chunk, tmp);
        total += chunk;
    }
    return total;
}

JNIEXPORT jint JNICALL Java_com_tama_pocket_NativeBridge_nativeSampleRate(JNIEnv *env, jclass cls) { return (jint)core_sample_rate; }
JNIEXPORT jdouble JNICALL Java_com_tama_pocket_NativeBridge_nativeFps(JNIEnv *env, jclass cls) { return (jdouble)core_fps; }
JNIEXPORT void JNICALL Java_com_tama_pocket_NativeBridge_nativeSetSpeed(JNIEnv *env, jclass cls, jint s) { (void)s; }

JNIEXPORT void JNICALL Java_com_tama_pocket_NativeBridge_nativeSetUart(JNIEnv *env, jclass cls, jboolean on) { opt_uart = on ? 1 : 0; }
JNIEXPORT jboolean JNICALL Java_com_tama_pocket_NativeBridge_nativeGetUart(JNIEnv *env, jclass cls) { return opt_uart ? JNI_TRUE : JNI_FALSE; }
JNIEXPORT void JNICALL Java_com_tama_pocket_NativeBridge_nativeSetOption(JNIEnv *env, jclass cls, jstring jKey, jint val) {
    const char *key = (*env)->GetStringUTFChars(env, jKey, 0);
    if (!key) return;
    if (strcmp(key,"lcd_ghosting")==0) opt_lcd_ghosting = val;
    else if (strcmp(key,"pixel_snap")==0) opt_pixel_snap = val;
    else if (strcmp(key,"lcd_opacity")==0) opt_lcd_opacity = val;
    else if (strcmp(key,"screen_scale")==0) opt_screen_scale = val;
    (*env)->ReleaseStringUTFChars(env, jKey, key);
}
JNIEXPORT jstring JNICALL Java_com_tama_pocket_NativeBridge_nativeGetUartLog(JNIEnv *env, jclass cls) {
    if (uart_log_len <= 0) return (*env)->NewStringUTF(env, "");
    uart_log[sizeof(uart_log)-1] = 0;
    return (*env)->NewStringUTF(env, uart_log);
}
JNIEXPORT void JNICALL Java_com_tama_pocket_NativeBridge_nativeClearUartLog(JNIEnv *env, jclass cls) { uart_log_len = 0; uart_log[0]=0; }
