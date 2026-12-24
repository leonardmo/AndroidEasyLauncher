/*
 * Decides where the telephone library (Linphone) plays and records. It cannot do this itself: it does not know the
 * music channel of a hearing aid (A2DP), and with the telephone channel (SCO) Samsung records from the hearing aid,
 * whatever microphone Android was asked for and claims to use.
 *
 * In a call (MODE_IN_COMMUNICATION, or recording for one) Samsung plays everything on the loudspeaker instead of the music
 * channel. So with a hearing aid the call looks like music and an ordinary recording; that is as loud, and stays there.
 *
 * Three functions of Android's AAudio are replaced for libraries loaded after this one; everything else stays Android's.
 */
#include <aaudio/AAudio.h>
#include <android/log.h>
#include <dlfcn.h>
#include <jni.h>
#include <stdatomic.h>

static atomic_int music;       /* id of the music channel to play on, 0 = leave it to the library */
static atomic_int microphone;  /* the same for the microphone */
static _Thread_local aaudio_direction_t direction; /* of the stream being prepared on this thread */

static void *real(const char *name) {
    static void *library;
    if (!library) library = dlopen("libaaudio.so", RTLD_NOW);
    return dlsym(library, name);
}

__attribute__((visibility("default")))
void AAudioStreamBuilder_setDirection(AAudioStreamBuilder *builder, aaudio_direction_t wanted) {
    ((void (*)(AAudioStreamBuilder *, aaudio_direction_t)) real("AAudioStreamBuilder_setDirection"))(builder, wanted);
    direction = wanted;
    /* The library has chosen a device just before this. */
    int id = atomic_load(wanted == AAUDIO_DIRECTION_INPUT ? &microphone : &music);
    if (id) ((void (*)(AAudioStreamBuilder *, int32_t)) real("AAudioStreamBuilder_setDeviceId"))(builder, id);
    __android_log_print(ANDROID_LOG_INFO, "CallSound", "%s %d", wanted == AAUDIO_DIRECTION_INPUT ? "records from" : "plays on", id);
}

__attribute__((visibility("default")))
void AAudioStreamBuilder_setUsage(AAudioStreamBuilder *builder, aaudio_usage_t usage) {
    if (direction == AAUDIO_DIRECTION_OUTPUT && atomic_load(&music)) usage = AAUDIO_USAGE_MEDIA;
    ((void (*)(AAudioStreamBuilder *, aaudio_usage_t)) real("AAudioStreamBuilder_setUsage"))(builder, usage);
}

__attribute__((visibility("default")))
void AAudioStreamBuilder_setInputPreset(AAudioStreamBuilder *builder, aaudio_input_preset_t preset) {
    if (atomic_load(&music)) preset = AAUDIO_INPUT_PRESET_GENERIC;
    ((void (*)(AAudioStreamBuilder *, aaudio_input_preset_t)) real("AAudioStreamBuilder_setInputPreset"))(builder, preset);
}

JNIEXPORT void JNICALL Java_de_einfach_start_CallSound_set(JNIEnv *env, jobject self, jint channel, jint mic) {
    (void) env; (void) self;
    atomic_store(&music, channel);
    atomic_store(&microphone, mic);
}
