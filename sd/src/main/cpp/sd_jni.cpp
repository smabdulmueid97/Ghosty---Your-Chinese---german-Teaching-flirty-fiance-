// JNI bridge to stable-diffusion.cpp: image and video generation with the user's own models.
#include <jni.h>
#include <android/log.h>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>
#include "stable-diffusion.h"

#define TAG "GhostySD"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

static sd_ctx_t *g_ctx = nullptr;
static std::mutex g_mu;
static JNIEnv *g_env = nullptr;
static jobject g_cb = nullptr;
static jmethodID g_onStep = nullptr;
static std::string g_err;

static void log_cb(enum sd_log_level_t level, const char *text, void *) {
    if (level >= SD_LOG_WARN) LOGE("%s", text); else if (level == SD_LOG_INFO) LOGI("%s", text);
}
static void progress_cb(int step, int steps, float, void *) {
    if (g_env && g_cb && g_onStep) g_env->CallVoidMethod(g_cb, g_onStep, step, steps);
}
static std::string jstr(JNIEnv *env, jstring s) {
    if (!s) return "";
    const char *c = env->GetStringUTFChars(s, nullptr);
    std::string r(c);
    env->ReleaseStringUTFChars(s, c);
    return r;
}
static void fail(const char *what) {
    const char *e = sd_get_last_error();
    g_err = std::string(what) + (e && *e ? std::string(": ") + e : "");
    LOGE("%s", g_err.c_str());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_ghosty_sd_ImageGen_nativeLoad(JNIEnv *env, jobject, jstring jmodel, jstring jdiff, jstring jvae,
                                       jstring jclip, jstring jt5, jstring jllm, jint threads) {
    std::lock_guard<std::mutex> lk(g_mu);
    if (g_ctx) { sd_ctx_free(g_ctx); g_ctx = nullptr; }
    sd_set_log_callback(log_cb, nullptr);
    sd_ctx_opt_t *o = sd_ctx_opt_create();
    struct { const char *key; std::string val; } paths[] = {
        {"model_path", jstr(env, jmodel)}, {"diffusion_model_path", jstr(env, jdiff)}, {"vae_path", jstr(env, jvae)},
        {"clip_l_path", jstr(env, jclip)}, {"t5xxl_path", jstr(env, jt5)}, {"llm_path", jstr(env, jllm)},
    };
    bool ok = o != nullptr;
    for (auto &p : paths)
        if (ok && !p.val.empty()) ok = sd_opt_set_string(o, p.key, p.val.c_str()) == SD_STATUS_OK;
    if (ok) ok = sd_opt_set_int(o, "n_threads", threads) == SD_STATUS_OK;
    if (ok) sd_opt_set_bool(o, "enable_mmap", true);
    if (ok) ok = sd_ctx_create(o, &g_ctx) == SD_STATUS_OK && g_ctx;
    if (o) sd_opt_free(o);
    if (!ok) { fail("load failed"); g_ctx = nullptr; return JNI_FALSE; }
    g_err.clear();
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_ghosty_sd_ImageGen_nativeFree(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lk(g_mu);
    if (g_ctx) { sd_ctx_free(g_ctx); g_ctx = nullptr; }
}

extern "C" JNIEXPORT void JNICALL
Java_com_ghosty_sd_ImageGen_nativeCancel(JNIEnv *, jobject) {
    if (g_ctx) sd_cancel_generation(g_ctx, SD_CANCEL_ALL);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_ghosty_sd_ImageGen_nativeLastError(JNIEnv *env, jobject) { return env->NewStringUTF(g_err.c_str()); }

// Shared option setup. Values <= 0 / empty are left at the model's defaults.
static bool common_opts(JNIEnv *env, sd_opt_t *o, jstring jprompt, jstring jneg, jint w, jint h, jint steps,
                        jfloat cfg, jstring jmethod, jlong seed) {
    std::string prompt = jstr(env, jprompt), neg = jstr(env, jneg), method = jstr(env, jmethod);
    bool ok = sd_opt_set_string(o, "prompt", prompt.c_str()) == SD_STATUS_OK
              && sd_opt_set_int(o, "width", w) == SD_STATUS_OK
              && sd_opt_set_int(o, "height", h) == SD_STATUS_OK
              && sd_opt_set_int(o, "seed", (int64_t) seed) == SD_STATUS_OK;
    if (ok && !neg.empty()) ok = sd_opt_set_string(o, "negative_prompt", neg.c_str()) == SD_STATUS_OK;
    if (ok && steps > 0) ok = sd_opt_set_int(o, "sample.steps", steps) == SD_STATUS_OK;
    if (ok && cfg > 0) ok = sd_opt_set_float(o, "sample.guidance.txt_cfg", cfg) == SD_STATUS_OK;
    if (ok && !method.empty()) ok = sd_opt_set_string(o, "sample.method", method.c_str()) == SD_STATUS_OK;
    return ok;
}

static sd_tensor_t *init_tensor(JNIEnv *env, jbyteArray rgb, jint w, jint h) {
    if (!rgb) return nullptr;
    jsize n = env->GetArrayLength(rgb);
    if (n != w * h * 3) return nullptr;
    std::vector<uint8_t> buf(n);
    env->GetByteArrayRegion(rgb, 0, n, (jbyte *) buf.data());
    int64_t shape[3] = {3, w, h};
    return sd_tensor_create(SD_TENSOR_U8, 3, shape, buf.data(), buf.size());
}

// Output: header of little-endian int32 (width, height, frames, fps) then RGB bytes, frame after frame.
static jbyteArray pack(JNIEnv *env, const sd_tensor_t *t, int fps) {
    if (sd_tensor_dim(t, 0) != 3) { g_err = "unexpected channel count"; return nullptr; }
    int64_t w = sd_tensor_dim(t, 1), h = sd_tensor_dim(t, 2);
    int64_t frames = sd_tensor_rank(t) >= 4 ? sd_tensor_dim(t, 3) : 1;
    size_t bytes = sd_tensor_byte_size(t);
    jbyteArray out = env->NewByteArray((jsize) (16 + bytes));
    if (!out) { g_err = "out of memory"; return nullptr; }
    int32_t hdr[4] = {(int32_t) w, (int32_t) h, (int32_t) frames, fps};
    env->SetByteArrayRegion(out, 0, 16, (const jbyte *) hdr);
    env->SetByteArrayRegion(out, 16, (jsize) bytes, (const jbyte *) sd_tensor_data(t));
    return out;
}

static void begin(JNIEnv *env, jobject cb) {
    g_env = env; g_cb = cb;
    g_onStep = cb ? env->GetMethodID(env->GetObjectClass(cb), "onStep", "(II)V") : nullptr;
    sd_set_progress_callback(progress_cb, nullptr);
}
static void end() { sd_set_progress_callback(nullptr, nullptr); g_env = nullptr; g_cb = nullptr; }

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_ghosty_sd_ImageGen_nativeGenerate(JNIEnv *env, jobject, jstring jprompt, jstring jneg, jint w, jint h,
                                           jint steps, jfloat cfg, jstring jmethod, jlong seed, jfloat strength,
                                           jbyteArray initRgb, jobject cb) {
    std::lock_guard<std::mutex> lk(g_mu);
    if (!g_ctx) { g_err = "no image model loaded"; return nullptr; }
    begin(env, cb);
    sd_img_gen_opt_t *o = sd_img_gen_opt_create();
    bool ok = o && common_opts(env, o, jprompt, jneg, w, h, steps, cfg, jmethod, seed);
    sd_tensor_t *init = init_tensor(env, initRgb, w, h);
    if (ok && init) ok = sd_opt_set_tensor(o, "init_image", init) == SD_STATUS_OK
                         && sd_opt_set_float(o, "strength", strength) == SD_STATUS_OK;
    jbyteArray out = nullptr;
    sd_result_t *res = nullptr;
    if (ok && sd_generate_image(g_ctx, o, &res) == SD_STATUS_OK && res && sd_result_get_image_count(res) > 0)
        out = pack(env, sd_result_get_image(res, 0), 0);
    else fail("image generation failed");
    if (res) sd_result_free(res);
    if (init) sd_tensor_free(init);
    if (o) sd_opt_free(o);
    end();
    return out;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_ghosty_sd_ImageGen_nativeGenerateVideo(JNIEnv *env, jobject, jstring jprompt, jstring jneg, jint w, jint h,
                                                jint frames, jint fps, jint steps, jfloat cfg, jstring jmethod,
                                                jlong seed, jbyteArray initRgb, jobject cb) {
    std::lock_guard<std::mutex> lk(g_mu);
    if (!g_ctx) { g_err = "no video model loaded"; return nullptr; }
    if (!sd_ctx_supports_video_generation(g_ctx)) { g_err = "this model can't make videos"; return nullptr; }
    begin(env, cb);
    sd_vid_gen_opt_t *o = sd_vid_gen_opt_create();
    bool ok = o && common_opts(env, o, jprompt, jneg, w, h, steps, cfg, jmethod, seed);
    if (ok && frames > 0) ok = sd_opt_set_int(o, "video_frames", frames) == SD_STATUS_OK;
    if (ok && fps > 0) ok = sd_opt_set_int(o, "fps", fps) == SD_STATUS_OK;
    sd_tensor_t *init = init_tensor(env, initRgb, w, h);
    if (ok && init) ok = sd_opt_set_tensor(o, "init_image", init) == SD_STATUS_OK;
    jbyteArray out = nullptr;
    sd_result_t *res = nullptr;
    if (ok && sd_generate_video(g_ctx, o, &res) == SD_STATUS_OK && res) {
        const sd_video_t *v = sd_result_get_video(res);
        if (v && v->data) out = pack(env, v->data, v->fps > 0 ? v->fps : fps);
        else fail("no video in result");
    } else fail("video generation failed");
    if (res) sd_result_free(res);
    if (init) sd_tensor_free(init);
    if (o) sd_opt_free(o);
    end();
    return out;
}
