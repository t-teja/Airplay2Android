#include <jni.h>
#include <string.h>
#include <android/log.h>
#include "playfair/playfair.h"

#define LOG_TAG "FairPlayNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

/**
 * Decrypts the 72-byte FairPlay ekey into a 16-byte AES key.
 * message3 is the 164-byte fp-setup handshake request retained from the client.
 */
JNIEXPORT jbyteArray JNICALL
Java_com_airplaymonitor_app_protocol_FairPlayNative_decrypt(
        JNIEnv *env, jclass clazz,
        jbyteArray message3Arr,
        jbyteArray ekeyArr) {
    if (message3Arr == NULL || ekeyArr == NULL) {
        return NULL;
    }

    jsize msgLen = (*env)->GetArrayLength(env, message3Arr);
    jsize ekeyLen = (*env)->GetArrayLength(env, ekeyArr);
    if (msgLen < 164 || ekeyLen < 72) {
        LOGE("Invalid lengths: message3=%d ekey=%d", msgLen, ekeyLen);
        return NULL;
    }

    jbyte *message3 = (*env)->GetByteArrayElements(env, message3Arr, NULL);
    jbyte *ekey = (*env)->GetByteArrayElements(env, ekeyArr, NULL);
    if (!message3 || !ekey) {
        if (message3) (*env)->ReleaseByteArrayElements(env, message3Arr, message3, JNI_ABORT);
        if (ekey) (*env)->ReleaseByteArrayElements(env, ekeyArr, ekey, JNI_ABORT);
        return NULL;
    }

    unsigned char keyOut[16];
    memset(keyOut, 0, sizeof(keyOut));
    playfair_decrypt((unsigned char *) message3, (unsigned char *) ekey, keyOut);

    (*env)->ReleaseByteArrayElements(env, message3Arr, message3, JNI_ABORT);
    (*env)->ReleaseByteArrayElements(env, ekeyArr, ekey, JNI_ABORT);

    jbyteArray result = (*env)->NewByteArray(env, 16);
    if (result) {
        (*env)->SetByteArrayRegion(env, result, 0, 16, (jbyte *) keyOut);
    }
    LOGI("FairPlay decrypt completed");
    return result;
}
