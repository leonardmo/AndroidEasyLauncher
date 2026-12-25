/*
 * Decides where the telephone library (Linphone) plays and records. It cannot do this itself: it does not know the
 * music channel of a hearing aid (A2DP), and with the telephone channel (SCO) Samsung records from the hearing aid,
 * whatever microphone Android was asked for and claims to use.
 *
 * In a call (MODE_IN_COMMUNICATION, or recording for one) Samsung plays everything on the loudspeaker instead of the music
 * channel, and the other side hears a voice muffled by its removal of echo and noise. So a call
 * looks like music and like speech recognition, the recording Samsung changes least. The echo of the loudspeaker is then
 * removed by the library, which only does that if it believes that the device cannot (the last function below).
 *
 * Four functions of Android's AAudio and two of the library (the other one in callclean.c) are replaced for libraries loaded after this one.
 */
#include <aaudio/AAudio.h>
#include <android/log.h>
#include <dlfcn.h>
#include <jni.h>
#include <stdatomic.h>

static atomic_int music;       /* id of the device to play on as music, 0 = leave it to the library */
static atomic_int microphone;  /* the same for the microphone */
static atomic_int playing;     /* where Android says the sound opened last really plays */
/* Milliseconds until the loudspeaker is heard in the microphone. Tried on a Galaxy Tab S10 FE: with 30 and 60 the echo is gone
 * down to the noise of the room, with 10 and 100 most of it stays. */
#define ECHO_DELAY 45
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
    if (atomic_load(&music)) preset = AAUDIO_INPUT_PRESET_VOICE_RECOGNITION;
    ((void (*)(AAudioStreamBuilder *, aaudio_input_preset_t)) real("AAudioStreamBuilder_setInputPreset"))(builder, preset);
}

__attribute__((visibility("default")))
aaudio_result_t AAudioStreamBuilder_openStream(AAudioStreamBuilder *builder, AAudioStream **stream) {
    aaudio_result_t r = ((aaudio_result_t (*)(AAudioStreamBuilder *, AAudioStream **)) real("AAudioStreamBuilder_openStream"))(builder, stream);
    if (direction == AAUDIO_DIRECTION_OUTPUT) {
        int id = r == AAUDIO_OK ? ((int32_t (*)(AAudioStream *)) real("AAudioStream_getDeviceId"))(*stream) : 0;
        atomic_store(&playing, id);
        __android_log_print(ANDROID_LOG_INFO, "CallSound", "opened on %d, %d", id, r);
    }
    return r;
}

/* As the library expects it (5.4.128; its own is in mediastreamer2/devices.h). No flags: no echo removal built in. The library
 * follows the pointer behind them, so a field forgotten here ends the app at the first call: look again after every update. */
struct sound_device { const char *manufacturer, *model, *platform; unsigned int flags; int delay, rate; const void *gains, *spare[4]; };

__attribute__((visibility("default")))
struct sound_device *ms_devices_info_get_sound_device_description(void *devices) {
    (void) devices;
    static struct sound_device own = { .manufacturer = "any", .model = "any", .platform = "any", .delay = ECHO_DELAY };
    return &own;
}

JNIEXPORT void JNICALL Java_de_einfach_start_CallSound_set(JNIEnv *env, jobject self, jint channel, jint mic) {
    (void) env; (void) self;
    atomic_store(&music, channel);
    atomic_store(&microphone, mic);
}

JNIEXPORT jint JNICALL Java_de_einfach_start_CallSound_playing(JNIEnv *env, jobject self) {
    (void) env; (void) self;
    return atomic_load(&playing);
}
