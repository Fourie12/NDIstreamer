#include <jni.h>
#include "Processing.NDI.Lib.h"
#include <android/log.h>

#define LOG_TAG "NDIWrapper"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_example_ndimonitor_NDIStreamer_nativeInitialize(JNIEnv *env, jobject /* this */, jstring source_name) {
    LOGI("Initializing NDI");

    if (!NDIlib_initialize()) {
        LOGE("Failed to initialize NDI");
        return 0;
    }

    const char* name = env->GetStringUTFChars(source_name, nullptr);
    LOGI("Creating NDI sender with name: %s", name);

    NDIlib_send_create_t send_create;
    send_create.p_ndi_name = name;
    send_create.p_groups = nullptr;           // Add this
    send_create.clock_video = true;           // Add this
    send_create.clock_audio = false;          // Add this

    NDIlib_send_instance_t pNDI_send = NDIlib_send_create(&send_create);

    env->ReleaseStringUTFChars(source_name, name);

    if (pNDI_send) {
        LOGI("NDI sender created successfully");
    } else {
        LOGE("Failed to create NDI sender");
    }

    return reinterpret_cast<jlong>(pNDI_send);
}

JNIEXPORT jboolean JNICALL
Java_com_example_ndimonitor_NDIStreamer_nativeSendFrame(JNIEnv *env, jobject /* this */, jlong handle, jbyteArray data, jint width, jint height) {
    if (handle == 0) return JNI_FALSE;

    NDIlib_send_instance_t pNDI_send = reinterpret_cast<NDIlib_send_instance_t>(handle);

    jsize data_length = env->GetArrayLength(data);
    jsize expected_size = width * height * 4;

    LOGI("Frame: %dx%d, data_length=%d, expected=%d", width, height, data_length, expected_size);

    if (data_length != expected_size) {
        LOGE("Data size mismatch! Expected %d, got %d", expected_size, data_length);
        return JNI_FALSE;
    }

    jbyte* frame_data = env->GetByteArrayElements(data, nullptr);

    NDIlib_video_frame_v2_t video_frame;
    video_frame.xres = width;
    video_frame.yres = height;
    video_frame.FourCC = NDIlib_FourCC_video_type_RGBA;  // Make sure this matches your header
    video_frame.frame_rate_N = 30;
    video_frame.frame_rate_D = 1;
    video_frame.picture_aspect_ratio = (float)width / (float)height;
    video_frame.frame_format_type = NDIlib_frame_format_type_progressive;
    video_frame.timecode = NDIlib_send_timecode_synthesize;
    video_frame.p_data = (uint8_t*)frame_data;
    video_frame.line_stride_in_bytes = width * 4;
    video_frame.p_metadata = nullptr;         // Add this
    video_frame.timestamp = 0;                // Add this

    NDIlib_send_send_video_v2(pNDI_send, &video_frame);

    env->ReleaseByteArrayElements(data, frame_data, JNI_ABORT);

    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_example_ndimonitor_NDIStreamer_nativeDestroy(JNIEnv *env, jobject, jlong handle) {
    if (handle == 0) return;

    LOGI("Destroying NDI sender");
    NDIlib_send_instance_t pNDI_send = reinterpret_cast<NDIlib_send_instance_t>(handle);
    NDIlib_send_destroy(pNDI_send);
}

} // extern "C"