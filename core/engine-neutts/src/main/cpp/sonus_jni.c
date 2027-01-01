/*
 * JNI bridge between NeuttsNative.kt and libneutts.so (upstream neutts.h).
 *
 * Kept deliberately thin: every function marshals JNI types -> C types, calls the
 * neutts_* API, and maps the status back. All policy (chunking, streaming,
 * cancellation) lives in Kotlin (NeuttsEngine); this file only converts.
 *
 * The audio callback crosses back into Java per PCM block: the Kotlin callback's
 * Boolean decides whether streaming continues (false stops the native call).
 */
#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "include/neutts.h"

static const char *field_or(JNIEnv *env, jstring s, const char *dflt) {
    return s ? (*env)->GetStringUTFChars(env, s, NULL) : dflt;
}

JNIEXPORT jstring JNICALL
Java_com_sonus_core_engine_neutts_NeuttsNative_nativeVersion(JNIEnv *env, jclass clazz) {
    (void)clazz;
    return (*env)->NewStringUTF(env, neutts_version());
}

JNIEXPORT jstring JNICALL
Java_com_sonus_core_engine_neutts_NeuttsNative_nativeLastError(JNIEnv *env, jclass clazz) {
    (void)clazz;
    const char *e = neutts_last_error();
    return (*env)->NewStringUTF(env, e ? e : "");
}

JNIEXPORT jint JNICALL
Java_com_sonus_core_engine_neutts_NeuttsNative_nativeSampleRate(JNIEnv *env, jclass clazz) {
    (void)env; (void)clazz;
    return NEUTTS_SAMPLE_RATE;
}

JNIEXPORT jlong JNICALL
Java_com_sonus_core_engine_neutts_NeuttsNative_nativeModelOpen(
        JNIEnv *env, jclass clazz, jstring backbone, jstring decoder, jstring dataDir, jint nThreads) {
    (void)clazz;
    neutts_options opts = neutts_options_default();
    opts.n_threads = nThreads;
    const char *dd = field_or(env, dataDir, NULL);
    if (dd) opts.data_dir = dd;
    neutts_model *model = NULL;
    neutts_status st = neutts_model_open(field_or(env, backbone, ""), field_or(env, decoder, ""), &opts, &model);
    if (dataDir) (*env)->ReleaseStringUTFChars(env, dataDir, dd);
    return (st == NEUTTS_OK) ? (jlong)(intptr_t)model : 0;
}

JNIEXPORT void JNICALL
Java_com_sonus_core_engine_neutts_NeuttsNative_nativeModelClose(JNIEnv *env, jclass clazz, jlong modelPtr) {
    (void)env; (void)clazz;
    neutts_model_close((neutts_model *)(intptr_t)modelPtr);
}

JNIEXPORT jboolean JNICALL
Java_com_sonus_core_engine_neutts_NeuttsNative_nativeSupportsLanguage(
        JNIEnv *env, jclass clazz, jlong modelPtr, jstring language) {
    (void)clazz;
    const char *lang = field_or(env, language, "en");
    int r = neutts_supports_language((neutts_model *)(intptr_t)modelPtr, lang);
    if (language) (*env)->ReleaseStringUTFChars(env, language, lang);
    return r ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL
Java_com_sonus_core_engine_neutts_NeuttsNative_nativeVoiceOpen(
        JNIEnv *env, jclass clazz, jlong modelPtr, jstring voicePath, jstring transcript, jstring language) {
    (void)clazz;
    const char *path = field_or(env, voicePath, "");
    const char *tr = field_or(env, transcript, "");
    const char *lang = field_or(env, language, "en");
    neutts_voice *voice = NULL;
    neutts_status st = neutts_voice_open((neutts_model *)(intptr_t)modelPtr, path, tr, lang, &voice);
    if (voicePath) (*env)->ReleaseStringUTFChars(env, voicePath, path);
    if (transcript) (*env)->ReleaseStringUTFChars(env, transcript, tr);
    if (language) (*env)->ReleaseStringUTFChars(env, language, lang);
    return (st == NEUTTS_OK) ? (jlong)(intptr_t)voice : 0;
}

JNIEXPORT void JNICALL
Java_com_sonus_core_engine_neutts_NeuttsNative_nativeVoiceClose(JNIEnv *env, jclass clazz, jlong voicePtr) {
    (void)env; (void)clazz;
    neutts_voice_close((neutts_voice *)(intptr_t)voicePtr);
}

JNIEXPORT jint JNICALL
Java_com_sonus_core_engine_neutts_NeuttsNative_nativeVoiceCreateEx(
        JNIEnv *env, jclass clazz, jlong modelPtr, jstring encoderPath, jfloatArray samples,
        jint sampleRate, jstring transcript, jstring language, jstring outPath, jintArray outWarnings) {
    (void)clazz;
    jsize n = (*env)->GetArrayLength(env, samples);
    jfloat *buf = (*env)->GetFloatArrayElements(env, samples, NULL);
    const char *enc = field_or(env, encoderPath, "");
    const char *tr = field_or(env, transcript, "");
    const char *lang = field_or(env, language, "en");
    const char *out = field_or(env, outPath, "");
    uint32_t warnings = 0;
    neutts_status st = neutts_voice_create_ex(
        (neutts_model *)(intptr_t)modelPtr, enc, buf, (size_t)n, sampleRate, tr, lang, out, &warnings);
    if (samples) (*env)->ReleaseFloatArrayElements(env, samples, buf, JNI_ABORT);
    if (encoderPath) (*env)->ReleaseStringUTFChars(env, encoderPath, enc);
    if (transcript) (*env)->ReleaseStringUTFChars(env, transcript, tr);
    if (language) (*env)->ReleaseStringUTFChars(env, language, lang);
    if (outPath) (*env)->ReleaseStringUTFChars(env, outPath, out);
    if (outWarnings && (*env)->GetArrayLength(env, outWarnings) >= 1) {
        (*env)->SetIntArrayRegion(env, outWarnings, 0, 1, (jint *)&warnings);
    }
    return (jint)st;
}

/* --- streaming synthesis ------------------------------------------------- */

typedef struct {
    JNIEnv *env;
    jobject callback;      /* NeuttsNative.AudioStreamCallback */
    jmethodID onAudio;     /* onAudio([F)Z */
} stream_ctx;

static int audio_cb(const float *samples, size_t n, void *user) {
    stream_ctx *ctx = (stream_ctx *)user;
    JNIEnv *env = ctx->env;
    jfloatArray arr = (*env)->NewFloatArray(env, (jsize)n);
    if (!arr) return 0;
    (*env)->SetFloatArrayRegion(env, arr, 0, (jsize)n, samples);
    jboolean cont = (*env)->CallBooleanMethod(env, ctx->callback, ctx->onAudio, arr);
    (*env)->DeleteLocalRef(env, arr);
    if ((*env)->ExceptionCheck(env)) { (*env)->ExceptionClear(env); return 0; }
    return cont ? 1 : 0;
}

JNIEXPORT jint JNICALL
Java_com_sonus_core_engine_neutts_NeuttsNative_nativeSynthesizeStream(
        JNIEnv *env, jclass clazz, jlong modelPtr, jlong voicePtr, jstring text, jstring language,
        jlong seed, jobject callback, jbooleanArray outCutShort) {
    (void)clazz; (void)outCutShort;
    const char *t = field_or(env, text, "");
    const char *lang = field_or(env, language, "en");
    stream_ctx ctx = { env, callback, NULL };
    jclass cbClass = (*env)->GetObjectClass(env, callback);
    ctx.onAudio = cbClass ? (*env)->GetMethodID(env, cbClass, "onAudio", "([F)Z") : NULL;
    neutts_status st = NEUTTS_ERR_INTERNAL;
    if (ctx.onAudio) {
        st = neutts_synthesize_stream(
            (neutts_model *)(intptr_t)modelPtr, (neutts_voice *)(intptr_t)voicePtr,
            t, lang, (uint64_t)seed, audio_cb, &ctx, NULL);
    }
    if (text) (*env)->ReleaseStringUTFChars(env, text, t);
    if (language) (*env)->ReleaseStringUTFChars(env, language, lang);
    return (jint)st;
}
