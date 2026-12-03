// Ghosty native engine: thin JNI wrapper around llama.cpp
#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <mutex>
#include <string>
#include <vector>
#include "llama.h"

#define TAG "GhostyNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

static llama_model *g_model = nullptr;
static llama_context *g_ctx = nullptr;
static const llama_vocab *g_vocab = nullptr;
static std::vector<llama_token> g_cached;   // tokens currently in KV cache
static std::atomic<bool> g_stop{false};
static std::mutex g_mu;
static int g_threads = 4;

static void free_all() {
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    g_vocab = nullptr;
    g_cached.clear();
}

// Return length of the longest prefix of s that is complete UTF-8
static jbyteArray to_bytes(JNIEnv *env, const std::string &s) {
    jbyteArray a = env->NewByteArray((jsize) s.size());
    env->SetByteArrayRegion(a, 0, (jsize) s.size(), (const jbyte *) s.data());
    return a;
}

static size_t valid_utf8_len(const std::string &s) {
    size_t i = 0, last_ok = 0, n = s.size();
    while (i < n) {
        unsigned char c = (unsigned char) s[i];
        size_t len = c < 0x80 ? 1 : (c >> 5) == 0x6 ? 2 : (c >> 4) == 0xE ? 3 : (c >> 3) == 0x1E ? 4 : 1;
        if (i + len > n) break;
        i += len;
        last_ok = i;
    }
    return last_ok;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_ghosty_app_Llama_nativeLoad(JNIEnv *env, jobject, jstring jpath, jint nCtx, jint nThreads) {
    std::lock_guard<std::mutex> lk(g_mu);
    free_all();
    llama_backend_init();
    const char *path = env->GetStringUTFChars(jpath, nullptr);
    llama_model_params mp = llama_model_default_params();
    g_model = llama_model_load_from_file(path, mp);
    env->ReleaseStringUTFChars(jpath, path);
    if (!g_model) { LOGE("model load failed"); return JNI_FALSE; }
    g_threads = nThreads > 0 ? nThreads : 4;
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = (uint32_t) nCtx;
    cp.n_batch = 512;
    cp.n_ubatch = 512;
    cp.n_threads = g_threads;
    cp.n_threads_batch = g_threads;
    g_ctx = llama_init_from_model(g_model, cp);
    if (!g_ctx) { LOGE("context init failed"); free_all(); return JNI_FALSE; }
    g_vocab = llama_model_get_vocab(g_model);
    LOGI("model loaded, ctx=%d threads=%d", nCtx, g_threads);
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_ghosty_app_Llama_nativeUnload(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lk(g_mu);
    free_all();
}

extern "C" JNIEXPORT void JNICALL
Java_com_ghosty_app_Llama_nativeStop(JNIEnv *, jobject) { g_stop = true; }

static std::string apply_template(const std::vector<std::string> &roles, const std::vector<std::string> &contents) {
    std::vector<llama_chat_message> msgs;
    size_t total = 0;
    for (size_t i = 0; i < roles.size(); i++) {
        msgs.push_back({roles[i].c_str(), contents[i].c_str()});
        total += contents[i].size() + 32;
    }
    const char *tmpl = llama_model_chat_template(g_model, nullptr);
    std::vector<char> buf(total * 2 + 1024);
    int n = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, buf.data(), (int) buf.size());
    if (n > (int) buf.size()) {
        buf.resize(n + 1);
        n = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, buf.data(), (int) buf.size());
    }
    if (n < 0) {  // unknown template: fall back to ChatML (Qwen format)
        std::string s;
        for (size_t i = 0; i < roles.size(); i++)
            s += "<|im_start|>" + roles[i] + "\n" + contents[i] + "<|im_end|>\n";
        return s + "<|im_start|>assistant\n";
    }
    return std::string(buf.data(), n);
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_ghosty_app_Llama_nativeGenerate(JNIEnv *env, jobject, jobjectArray jroles, jobjectArray jcontents,
                                         jint maxTokens, jfloat temp, jobject callback) {
    std::lock_guard<std::mutex> lk(g_mu);
    if (!g_ctx) return to_bytes(env, "");
    g_stop = false;

    std::vector<std::string> roles, contents;
    jsize n = env->GetArrayLength(jroles);
    for (jsize i = 0; i < n; i++) {
        auto r = (jstring) env->GetObjectArrayElement(jroles, i);
        auto c = env->GetObjectArrayElement(jcontents, i);
        const char *rs = env->GetStringUTFChars(r, nullptr);
        roles.emplace_back(rs);
        env->ReleaseStringUTFChars(r, rs);
        auto cb = (jbyteArray) c;
        jsize cl = env->GetArrayLength(cb);
        std::string cs((size_t) cl, '\0');
        env->GetByteArrayRegion(cb, 0, cl, (jbyte *) &cs[0]);
        contents.push_back(cs);
        env->DeleteLocalRef(r);
        env->DeleteLocalRef(c);
    }
    std::string prompt = apply_template(roles, contents);

    std::vector<llama_token> toks(prompt.size() + 16);
    int nt = llama_tokenize(g_vocab, prompt.c_str(), (int) prompt.size(), toks.data(), (int) toks.size(), true, true);
    if (nt < 0) { toks.resize(-nt); nt = llama_tokenize(g_vocab, prompt.c_str(), (int) prompt.size(), toks.data(), (int) toks.size(), true, true); }
    toks.resize(nt);

    int n_ctx = (int) llama_n_ctx(g_ctx);
    if (nt + maxTokens >= n_ctx) {
        LOGE("prompt too long: %d", nt);
        return to_bytes(env, "[context full]");
    }

    // Reuse KV cache for the shared prefix
    size_t common = 0;
    while (common < g_cached.size() && common < toks.size() && g_cached[common] == toks[common]) common++;
    if (common == toks.size()) common--;  // must evaluate at least one token
    llama_memory_t mem = llama_get_memory(g_ctx);
    if (!llama_memory_seq_rm(mem, 0, (llama_pos) common, -1)) {
        llama_memory_clear(mem, true);
        common = 0;
    }
    g_cached.resize(common);

    for (size_t i = common; i < toks.size(); i += 512) {
        int cnt = (int) std::min<size_t>(512, toks.size() - i);
        llama_batch b = llama_batch_get_one(toks.data() + i, cnt);
        if (llama_decode(g_ctx, b) != 0) {
            LOGE("decode prompt failed");
            llama_memory_clear(mem, true);
            g_cached.clear();
            return to_bytes(env, "[error]");
        }
        g_cached.insert(g_cached.end(), toks.begin() + i, toks.begin() + i + cnt);
    }

    auto sp = llama_sampler_chain_default_params();
    llama_sampler *smpl = llama_sampler_chain_init(sp);
    llama_sampler_chain_add(smpl, llama_sampler_init_penalties(llama_vocab_n_tokens(g_vocab), 64, 1.1f, 0.0f, 0.0f));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_p(0.9f, 1));
    llama_sampler_chain_add(smpl, llama_sampler_init_min_p(0.05f, 1));
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(temp));
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    jclass cls = env->GetObjectClass(callback);
    jmethodID onToken = env->GetMethodID(cls, "onToken", "([B)V");

    std::string out, pending;
    char piece[256];
    for (int i = 0; i < maxTokens && !g_stop; i++) {
        llama_token t = llama_sampler_sample(smpl, g_ctx, -1);
        if (llama_vocab_is_eog(g_vocab, t)) break;
        int len = llama_token_to_piece(g_vocab, t, piece, sizeof(piece), 0, false);
        if (len > 0) {
            pending.append(piece, len);
            size_t ok = valid_utf8_len(pending);
            if (ok > 0) {
                std::string emit = pending.substr(0, ok);
                pending.erase(0, ok);
                out += emit;
                jbyteArray jb = to_bytes(env, emit);
                env->CallVoidMethod(callback, onToken, jb);
                env->DeleteLocalRef(jb);
            }
        }
        llama_token tt = t;
        if (llama_decode(g_ctx, llama_batch_get_one(&tt, 1)) != 0) break;
        g_cached.push_back(t);
    }
    llama_sampler_free(smpl);
    return to_bytes(env, out);
}
