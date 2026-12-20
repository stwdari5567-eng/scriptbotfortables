#include <jni.h>
#include <android/log.h>
#include "engine.h"

#define LOG(...) __android_log_print(ANDROID_LOG_INFO, "CarpenterBot", __VA_ARGS__)

static JavaVM* g_vm = nullptr;
static jobject g_service = nullptr;
static jmethodID g_performStep = nullptr;
static Engine g_engine;

JNIEXPORT jint JNI_OnLoad(JavaVM* vm, void*) { g_vm = vm; return JNI_VERSION_1_6; }

static void callStep(const Step& step) {
    JNIEnv* env = nullptr;
    bool attached = false;
    if (g_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
        g_vm->AttachCurrentThread(&env, nullptr);
        attached = true;
    }
    if (g_service && g_performStep) {
        env->CallVoidMethod(g_service, g_performStep, static_cast<jint>(step.type),
                            step.x, step.y, step.endX, step.endY);
    }
    if (attached) g_vm->DetachCurrentThread();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_example_carpenterbot_Native_start(JNIEnv* env, jclass, jobject service, jstring script, jint cycles) {
    const char* chars = env->GetStringUTFChars(script, nullptr);
    auto steps = Engine::parse(chars);
    env->ReleaseStringUTFChars(script, chars);
    if (steps.empty()) return JNI_FALSE;

    g_engine.stop();
    if (g_service) env->DeleteGlobalRef(g_service);
    g_service = env->NewGlobalRef(service);
    g_performStep = env->GetMethodID(env->GetObjectClass(service), "performStep", "(IFFFF)V");
    LOG("start: %zu steps, cycles=%d", steps.size(), (int)cycles);
    return g_engine.start(std::move(steps), cycles, callStep) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_carpenterbot_Native_stop(JNIEnv*, jclass) { g_engine.stop(); }

extern "C" JNIEXPORT jboolean JNICALL
Java_com_example_carpenterbot_Native_isRunning(JNIEnv*, jclass) { return g_engine.running(); }
