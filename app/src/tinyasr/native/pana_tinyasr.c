#include <jni.h>
#include <stdint.h>
#include <string.h>

#include "tinyasr.h"

static void fail(JNIEnv *env) {
    jclass exception = (*env)->FindClass(env, "java/lang/IllegalStateException");
    if (exception != NULL) {
        (*env)->ThrowNew(env, exception, "TinyASR could not initialize or decode");
    }
}

JNIEXPORT jlong JNICALL Java_es_pana_TinyAsrNative_load(
    JNIEnv *env, jobject self, jbyteArray model_path, jbyteArray vad_path
) {
    (void)self;
    jbyte *model = (*env)->GetByteArrayElements(env, model_path, NULL);
    if (model == NULL) return 0;
    jbyte *vad = (*env)->GetByteArrayElements(env, vad_path, NULL);
    tinyasr_models *models = NULL;
    if (vad != NULL) {
        models = tinyasr_load_file((const char *)model, (const char *)vad, NULL, 0);
        (*env)->ReleaseByteArrayElements(env, vad_path, vad, JNI_ABORT);
        if (models == NULL) fail(env);
    }
    (*env)->ReleaseByteArrayElements(env, model_path, model, JNI_ABORT);
    return (jlong)(intptr_t)models;
}

JNIEXPORT jlong JNICALL Java_es_pana_TinyAsrNative_open(JNIEnv *env, jobject self, jlong model) {
    (void)self;
    tinyasr_session *session = tinyasr_session_new((tinyasr_models *)(intptr_t)model, "es", NULL, 0, 0, NULL, 0);
    if (session == NULL) fail(env);
    return (jlong)(intptr_t)session;
}

JNIEXPORT jbyteArray JNICALL Java_es_pana_TinyAsrNative_push(
    JNIEnv *env, jobject self, jlong session, jshortArray input, jint offset, jint count
) {
    (void)self;
    // At most one live-capture block. Never hold a JVM array during inference.
    jshort pcm[1600];
    float samples[1600];
    if (count < 1 || count > 1600) {
        fail(env);
        return NULL;
    }
    (*env)->GetShortArrayRegion(env, input, offset, count, pcm);
    if ((*env)->ExceptionCheck(env)) return NULL;
    for (jint i = 0; i < count; ++i) {
        samples[i] = pcm[i] / 32768.0f;
    }
    const char *json = tinyasr_session_push((tinyasr_session *)(intptr_t)session, samples, count);
    if (json == NULL) {
        fail(env);
        return NULL;
    }
    const jsize size = (jsize)strlen(json);
    jbyteArray utf8 = (*env)->NewByteArray(env, size);
    if (utf8 != NULL) (*env)->SetByteArrayRegion(env, utf8, 0, size, (const jbyte *)json);
    return utf8;
}

JNIEXPORT void JNICALL Java_es_pana_TinyAsrNative_closeStream(JNIEnv *env, jobject self, jlong session) {
    (void)env;
    (void)self;
    tinyasr_session_free((tinyasr_session *)(intptr_t)session);
}

JNIEXPORT void JNICALL Java_es_pana_TinyAsrNative_closeModel(JNIEnv *env, jobject self, jlong model) {
    (void)env;
    (void)self;
    tinyasr_free((tinyasr_models *)(intptr_t)model);
}
