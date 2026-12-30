#include <jni.h>
#include <android/asset_manager_jni.h>
#include <stdlib.h>
#include <string.h>
#ifdef WITH_TINYASR
#include <tinyasr.h>

typedef struct {
    tinyasr_models *models;
    tinyasr_session *session;
} Live;

static void dispose(Live *p) {
    if (!p) return;
    tinyasr_session_free(p->session);
    tinyasr_free(p->models);
    free(p);
}
static AAsset *asset(AAssetManager *manager, const char *name) {
    AAsset *a = manager ? AAssetManager_open(manager, name, AASSET_MODE_BUFFER) : NULL;
    if (a && AAsset_getLength64(a) <= 0) { AAsset_close(a); return NULL; }
    return a;
}
static jbyteArray bytes(JNIEnv *env, const char *s) {
    if (!s || strlen(s) > INT32_MAX) return NULL;
    jsize size = (jsize)strlen(s);
    jbyteArray out = (*env)->NewByteArray(env, size);
    if (out) (*env)->SetByteArrayRegion(env,out,0,size,(const jbyte *)s);
    return out;
}
#endif

JNIEXPORT jboolean JNICALL
Java_ly_anoma_hex_speech_TinyAsr_present(JNIEnv *env, jobject self, jobject assets) {
#ifdef WITH_TINYASR
    if (tinyasr_version() != 10) return JNI_FALSE;
    AAssetManager *m = AAssetManager_fromJava(env, assets);
    AAsset *model = asset(m,"en.tzf"), *vad = asset(m,"silero_vad.onnx");
    AAsset *hindi = asset(m,"hi-mr-ur.tzf");
    int ok = model && vad && hindi && AAsset_getLength64(hindi) == 42916681;
    if (hindi) AAsset_close(hindi);
    if (model) AAsset_close(model);
    if (vad) AAsset_close(vad);
    return ok;
#else
    return JNI_FALSE;
#endif
}

// Only the owning transcription worker calls these functions. Cancellation never frees a busy handle.
JNIEXPORT jlong JNICALL
Java_ly_anoma_hex_speech_TinyAsr_startSession(JNIEnv *env, jobject self, jobject assets, jstring language) {
#ifdef WITH_TINYASR
    if (!language || tinyasr_version() != 10) return 0;
    AAssetManager *m = AAssetManager_fromJava(env, assets);
    const char *code = (*env)->GetStringUTFChars(env,language,NULL);
    if (!code) return 0;
    const char *pack = !strcmp(code,"hi") ? "hi-mr-ur.tzf" :
        (!strcmp(code,"en") || !strcmp(code,"es") || !strcmp(code,"it") || !strcmp(code,"pt")) ? "en.tzf" : NULL;
    if (!pack) {
        (*env)->ReleaseStringUTFChars(env,language,code);
        return 0;
    }
    AAsset *model = asset(m,pack), *vad = asset(m,"silero_vad.onnx");
    Live *p = calloc(1,sizeof *p);
    char error[256];
    if (p && model && vad)
        p->models = tinyasr_load(AAsset_getBuffer(model), AAsset_getLength64(model),
                                 AAsset_getBuffer(vad), AAsset_getLength64(vad),error,sizeof error);
    if (model) AAsset_close(model);
    if (vad) AAsset_close(vad);
    if (p && p->models)
        p->session = tinyasr_session_new(p->models,code,NULL,0,0,error,sizeof error);
    (*env)->ReleaseStringUTFChars(env,language,code);
    if (p && p->session) return (jlong)(intptr_t)p;
    dispose(p);
#endif
    return 0;
}

JNIEXPORT jbyteArray JNICALL
Java_ly_anoma_hex_speech_TinyAsr_events(JNIEnv *env, jobject self, jlong handle, jshortArray audio, jint n) {
#ifdef WITH_TINYASR
    Live *p = (Live *)(intptr_t)handle;
    if (!p) return NULL;
    if (!audio) return bytes(env,tinyasr_session_finish(p->session));
    if (n <= 0 || n > 2048 || n > (*env)->GetArrayLength(env,audio)) return NULL;
    jshort block[2048];
    float pcm[2048];
    (*env)->GetShortArrayRegion(env,audio,0,n,block);
    if ((*env)->ExceptionCheck(env)) return NULL;
    for (int i=0; i<n; i++) pcm[i] = block[i]/32768.0f;
    return bytes(env,tinyasr_session_push(p->session,pcm,n));
#else
    return NULL;
#endif
}

JNIEXPORT void JNICALL
Java_ly_anoma_hex_speech_TinyAsr_dispose(JNIEnv *env, jobject self, jlong handle) {
#ifdef WITH_TINYASR
    dispose((Live *)(intptr_t)handle);
#endif
}
