/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * The technique derives from LibrePods (bluetooth_socket.cpp), Copyright (C) 2025 LibrePods
 * contributors, GPL-3.0-or-later. Rewritten for Auralis with error checks, December 2026.
 *
 * Android has no public way to open a classic L2CAP channel. The methods exist but are hidden, and
 * the runtime refuses to look them up for ordinary apps. A lookup from a thread without any managed
 * caller is trusted, so such a thread asks the runtime to exempt exactly the classes listed here.
 * This affects this process only.
 */
#include <jni.h>
#include <pthread.h>

namespace {

constexpr const char* kExemptions[] = {
    "Landroid/bluetooth/BluetoothSocket;",
    "Landroid/bluetooth/BluetoothDevice;",
    "Landroid/bluetooth/BluetoothA2dp;",
};
constexpr jsize kExemptionCount = sizeof(kExemptions) / sizeof(kExemptions[0]);

bool exempt(JNIEnv* env) {
    jclass runtimeClass = env->FindClass("dalvik/system/VMRuntime");
    jclass stringClass = env->FindClass("java/lang/String");
    if (runtimeClass == nullptr || stringClass == nullptr) return false;

    jmethodID getRuntime = env->GetStaticMethodID(runtimeClass, "getRuntime", "()Ldalvik/system/VMRuntime;");
    if (getRuntime == nullptr) return false;
    jmethodID setExemptions = env->GetMethodID(runtimeClass, "setHiddenApiExemptions", "([Ljava/lang/String;)V");
    if (setExemptions == nullptr) return false;

    jobjectArray signatures = env->NewObjectArray(kExemptionCount, stringClass, nullptr);
    if (signatures == nullptr) return false;
    for (jsize i = 0; i < kExemptionCount; i++) {
        jstring signature = env->NewStringUTF(kExemptions[i]);
        if (signature == nullptr) return false;
        env->SetObjectArrayElement(signatures, i, signature);
    }

    jobject runtime = env->CallStaticObjectMethod(runtimeClass, getRuntime);
    if (runtime == nullptr || env->ExceptionCheck()) return false;
    env->CallVoidMethod(runtime, setExemptions, signatures);
    return !env->ExceptionCheck();
}

void* exemptOnUnmanagedThread(void* argument) {
    auto* vm = static_cast<JavaVM*>(argument);
    JNIEnv* env = nullptr;
    if (vm->AttachCurrentThread(&env, nullptr) != JNI_OK) return nullptr;
    const bool succeeded = exempt(env);
    if (env->ExceptionCheck()) env->ExceptionClear();
    vm->DetachCurrentThread();
    return succeeded ? argument : nullptr;
}

}  // namespace

extern "C" JNIEXPORT jboolean JNICALL
Java_app_auralis_bluetooth_transport_HiddenApi_unlock(JNIEnv* env, jobject) {
    JavaVM* vm = nullptr;
    if (env->GetJavaVM(&vm) != JNI_OK) return JNI_FALSE;
    pthread_t thread;
    if (pthread_create(&thread, nullptr, exemptOnUnmanagedThread, vm) != 0) return JNI_FALSE;
    void* result = nullptr;
    pthread_join(thread, &result);
    return result != nullptr ? JNI_TRUE : JNI_FALSE;
}
