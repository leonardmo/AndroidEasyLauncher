LOCAL_PATH := $(call my-dir)
include $(CLEAR_VARS)
LOCAL_MODULE := callsound
LOCAL_SRC_FILES := callsound.c callclean.c
LOCAL_CFLAGS := -O3 -Wall -Wextra -Werror
LOCAL_LDLIBS := -llog -lm
# "global": libraries loaded later find our functions before Android's.
LOCAL_LDFLAGS := -Wl,-z,global
include $(BUILD_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := safe
LOCAL_SRC_FILES := safe.c
LOCAL_CFLAGS := -Wall -Wextra -Werror
include $(BUILD_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := listen
LOCAL_SRC_FILES := listen.c $(addprefix rnnoise/, denoise.c rnn.c pitch.c kiss_fft.c celt_lpc.c nnet.c nnet_default.c parse_lpcnet_weights.c rnnoise_data.c rnnoise_tables.c)
LOCAL_C_INCLUDES := $(LOCAL_PATH)/rnnoise
# Fast even in the debug build, which is the one installed: 10 ms of sound must be ready in much less than 10 ms.
LOCAL_CFLAGS := -O3 -DNDEBUG -Wno-unused-parameter
LOCAL_LDLIBS := -llog -laaudio -lm
include $(BUILD_SHARED_LIBRARY)
