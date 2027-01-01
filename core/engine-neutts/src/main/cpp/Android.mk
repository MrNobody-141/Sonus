# Builds libsonus_jni.so (our JNI bridge) against the prebuilt libneutts.so.
# libneutts.so provenance & how to rebuild it from upstream are documented in
# ARCHITECTURE.md §6 — swapping in a freshly built .so/.aar touches only this file.
LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)
LOCAL_MODULE := neutts
LOCAL_SRC_FILES := ../jniLibs/$(TARGET_ARCH_ABI)/libneutts.so
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := sonus_jni
LOCAL_SRC_FILES := sonus_jni.c
LOCAL_SHARED_LIBRARIES := neutts
LOCAL_C_INCLUDES := $(LOCAL_PATH)/include
LOCAL_LDLIBS := -llog
include $(BUILD_SHARED_LIBRARY)
