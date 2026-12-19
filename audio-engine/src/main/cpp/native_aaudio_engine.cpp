#include <jni.h>
#include <dlfcn.h>
#include <time.h>
#include <android/log.h>
#include <atomic>
#include <cmath>
#include <cstring>
#include <cstdint>
#include <algorithm>

#define LOG_TAG "SonicShieldNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

// AAudio C API constants (stable NDK ABI since Android 8.0/8.1)
using AAudioStream = struct AAudioStreamStruct;
using AAudioStreamBuilder = struct AAudioStreamBuilderStruct;
using aaudio_result_t = int32_t;
using aaudio_direction_t = int32_t;
using aaudio_format_t = int32_t;
using aaudio_sharing_mode_t = int32_t;
using aaudio_performance_mode_t = int32_t;
using aaudio_data_callback_result_t = int32_t;

constexpr aaudio_result_t AAUDIO_OK = 0;
constexpr aaudio_direction_t AAUDIO_DIRECTION_OUTPUT = 0;
constexpr aaudio_direction_t AAUDIO_DIRECTION_INPUT = 1;
constexpr aaudio_format_t AAUDIO_FORMAT_PCM_FLOAT = 2;
constexpr aaudio_sharing_mode_t AAUDIO_SHARING_MODE_EXCLUSIVE = 0;
constexpr aaudio_sharing_mode_t AAUDIO_SHARING_MODE_SHARED = 1;
constexpr aaudio_performance_mode_t AAUDIO_PERFORMANCE_MODE_LOW_LATENCY = 12;
constexpr int32_t AAUDIO_USAGE_MEDIA = 1;
constexpr int32_t AAUDIO_CONTENT_TYPE_MUSIC = 2;
constexpr int32_t AAUDIO_INPUT_PRESET_VOICE_RECOGNITION = 6;
constexpr int32_t AAUDIO_INPUT_PRESET_UNPROCESSED = 9;
constexpr aaudio_data_callback_result_t AAUDIO_CALLBACK_RESULT_CONTINUE = 0;
constexpr aaudio_data_callback_result_t AAUDIO_CALLBACK_RESULT_STOP = 1;

using AAudioDataCallback = aaudio_data_callback_result_t (*)(
    AAudioStream* stream, void* userData, void* audioData, int32_t numFrames);
using AAudioErrorCallback = void (*)(
    AAudioStream* stream, void* userData, aaudio_result_t error);

struct AAudioApi {
    void* handle = nullptr;
    aaudio_result_t (*createStreamBuilder)(AAudioStreamBuilder**) = nullptr;
    void (*builderSetDeviceId)(AAudioStreamBuilder*, int32_t) = nullptr;
    void (*builderSetDirection)(AAudioStreamBuilder*, aaudio_direction_t) = nullptr;
    void (*builderSetSampleRate)(AAudioStreamBuilder*, int32_t) = nullptr;
    void (*builderSetChannelCount)(AAudioStreamBuilder*, int32_t) = nullptr;
    void (*builderSetFormat)(AAudioStreamBuilder*, aaudio_format_t) = nullptr;
    void (*builderSetSharingMode)(AAudioStreamBuilder*, aaudio_sharing_mode_t) = nullptr;
    void (*builderSetPerformanceMode)(AAudioStreamBuilder*, aaudio_performance_mode_t) = nullptr;
    void (*builderSetUsage)(AAudioStreamBuilder*, int32_t) = nullptr;
    void (*builderSetContentType)(AAudioStreamBuilder*, int32_t) = nullptr;
    void (*builderSetInputPreset)(AAudioStreamBuilder*, int32_t) = nullptr;
    void (*builderSetDataCallback)(AAudioStreamBuilder*, AAudioDataCallback, void*) = nullptr;
    void (*builderSetErrorCallback)(AAudioStreamBuilder*, AAudioErrorCallback, void*) = nullptr;
    aaudio_result_t (*builderOpenStream)(AAudioStreamBuilder*, AAudioStream**) = nullptr;
    aaudio_result_t (*builderDelete)(AAudioStreamBuilder*) = nullptr;
    aaudio_result_t (*streamRequestStart)(AAudioStream*) = nullptr;
    aaudio_result_t (*streamRequestPause)(AAudioStream*) = nullptr;
    aaudio_result_t (*streamRequestStop)(AAudioStream*) = nullptr;
    aaudio_result_t (*streamClose)(AAudioStream*) = nullptr;
    aaudio_result_t (*streamRead)(AAudioStream*, void*, int32_t, int64_t) = nullptr;
    int32_t (*streamGetSampleRate)(AAudioStream*) = nullptr;
    int32_t (*streamGetFramesPerBurst)(AAudioStream*) = nullptr;
    int32_t (*streamGetBufferSizeInFrames)(AAudioStream*) = nullptr;
    int32_t (*streamSetBufferSizeInFrames)(AAudioStream*, int32_t) = nullptr;
    int32_t (*streamGetBufferCapacityInFrames)(AAudioStream*) = nullptr;
    int32_t (*streamGetXRunCount)(AAudioStream*) = nullptr;
    aaudio_sharing_mode_t (*streamGetSharingMode)(AAudioStream*) = nullptr;
    aaudio_performance_mode_t (*streamGetPerformanceMode)(AAudioStream*) = nullptr;
    int32_t (*streamGetDeviceId)(AAudioStream*) = nullptr;
    int64_t (*streamGetFramesRead)(AAudioStream*) = nullptr;
    int64_t (*streamGetFramesWritten)(AAudioStream*) = nullptr;
    aaudio_result_t (*streamGetTimestamp)(AAudioStream*, clockid_t, int64_t*, int64_t*) = nullptr;

    bool load() {
        if (handle != nullptr) return true;
        handle = dlopen("libaaudio.so", RTLD_NOW);
        if (!handle) return false;
        createStreamBuilder = reinterpret_cast<decltype(createStreamBuilder)>(dlsym(handle, "AAudio_createStreamBuilder"));
        builderSetDeviceId = reinterpret_cast<decltype(builderSetDeviceId)>(dlsym(handle, "AAudioStreamBuilder_setDeviceId"));
        builderSetDirection = reinterpret_cast<decltype(builderSetDirection)>(dlsym(handle, "AAudioStreamBuilder_setDirection"));
        builderSetSampleRate = reinterpret_cast<decltype(builderSetSampleRate)>(dlsym(handle, "AAudioStreamBuilder_setSampleRate"));
        builderSetChannelCount = reinterpret_cast<decltype(builderSetChannelCount)>(dlsym(handle, "AAudioStreamBuilder_setChannelCount"));
        builderSetFormat = reinterpret_cast<decltype(builderSetFormat)>(dlsym(handle, "AAudioStreamBuilder_setFormat"));
        builderSetSharingMode = reinterpret_cast<decltype(builderSetSharingMode)>(dlsym(handle, "AAudioStreamBuilder_setSharingMode"));
        builderSetPerformanceMode = reinterpret_cast<decltype(builderSetPerformanceMode)>(dlsym(handle, "AAudioStreamBuilder_setPerformanceMode"));
        builderSetUsage = reinterpret_cast<decltype(builderSetUsage)>(dlsym(handle, "AAudioStreamBuilder_setUsage"));
        builderSetContentType = reinterpret_cast<decltype(builderSetContentType)>(dlsym(handle, "AAudioStreamBuilder_setContentType"));
        builderSetInputPreset = reinterpret_cast<decltype(builderSetInputPreset)>(dlsym(handle, "AAudioStreamBuilder_setInputPreset"));
        builderSetDataCallback = reinterpret_cast<decltype(builderSetDataCallback)>(dlsym(handle, "AAudioStreamBuilder_setDataCallback"));
        builderSetErrorCallback = reinterpret_cast<decltype(builderSetErrorCallback)>(dlsym(handle, "AAudioStreamBuilder_setErrorCallback"));
        builderOpenStream = reinterpret_cast<decltype(builderOpenStream)>(dlsym(handle, "AAudioStreamBuilder_openStream"));
        builderDelete = reinterpret_cast<decltype(builderDelete)>(dlsym(handle, "AAudioStreamBuilder_delete"));
        streamRequestStart = reinterpret_cast<decltype(streamRequestStart)>(dlsym(handle, "AAudioStream_requestStart"));
        streamRequestPause = reinterpret_cast<decltype(streamRequestPause)>(dlsym(handle, "AAudioStream_requestPause"));
        streamRequestStop = reinterpret_cast<decltype(streamRequestStop)>(dlsym(handle, "AAudioStream_requestStop"));
        streamClose = reinterpret_cast<decltype(streamClose)>(dlsym(handle, "AAudioStream_close"));
        streamRead = reinterpret_cast<decltype(streamRead)>(dlsym(handle, "AAudioStream_read"));
        streamGetSampleRate = reinterpret_cast<decltype(streamGetSampleRate)>(dlsym(handle, "AAudioStream_getSampleRate"));
        streamGetFramesPerBurst = reinterpret_cast<decltype(streamGetFramesPerBurst)>(dlsym(handle, "AAudioStream_getFramesPerBurst"));
        streamGetBufferSizeInFrames = reinterpret_cast<decltype(streamGetBufferSizeInFrames)>(dlsym(handle, "AAudioStream_getBufferSizeInFrames"));
        streamSetBufferSizeInFrames = reinterpret_cast<decltype(streamSetBufferSizeInFrames)>(dlsym(handle, "AAudioStream_setBufferSizeInFrames"));
        streamGetBufferCapacityInFrames = reinterpret_cast<decltype(streamGetBufferCapacityInFrames)>(dlsym(handle, "AAudioStream_getBufferCapacityInFrames"));
        streamGetXRunCount = reinterpret_cast<decltype(streamGetXRunCount)>(dlsym(handle, "AAudioStream_getXRunCount"));
        streamGetSharingMode = reinterpret_cast<decltype(streamGetSharingMode)>(dlsym(handle, "AAudioStream_getSharingMode"));
        streamGetPerformanceMode = reinterpret_cast<decltype(streamGetPerformanceMode)>(dlsym(handle, "AAudioStream_getPerformanceMode"));
        streamGetDeviceId = reinterpret_cast<decltype(streamGetDeviceId)>(dlsym(handle, "AAudioStream_getDeviceId"));
        streamGetFramesRead = reinterpret_cast<decltype(streamGetFramesRead)>(dlsym(handle, "AAudioStream_getFramesRead"));
        streamGetFramesWritten = reinterpret_cast<decltype(streamGetFramesWritten)>(dlsym(handle, "AAudioStream_getFramesWritten"));
        streamGetTimestamp = reinterpret_cast<decltype(streamGetTimestamp)>(dlsym(handle, "AAudioStream_getTimestamp"));

        return createStreamBuilder && builderOpenStream && streamRequestStart && streamClose && streamRead;
    }
};

// Lock-free SPSC ring buffer for pushing captured audio frames to Kotlin analyzer thread
struct SpscRingBuffer {
    static constexpr int kCapacity = 32768; // Power of 2
    static constexpr int kMask = kCapacity - 1;
    float data[kCapacity]{};
    std::atomic<uint32_t> writeIdx{0};
    std::atomic<uint32_t> readIdx{0};
    std::atomic<uint64_t> overruns{0};

    void reset() {
        readIdx.store(0, std::memory_order_relaxed);
        writeIdx.store(0, std::memory_order_relaxed);
        overruns.store(0, std::memory_order_relaxed);
    }

    void write(const float* src, int count) {
        uint32_t w = writeIdx.load(std::memory_order_relaxed);
        uint32_t r = readIdx.load(std::memory_order_acquire);
        uint32_t free = kCapacity - (w - r);
        if (static_cast<uint32_t>(count) > free) {
            overruns.fetch_add(1, std::memory_order_relaxed);
            count = static_cast<int>(free);
        }
        for (int i = 0; i < count; ++i) {
            data[(w + i) & kMask] = src[i];
        }
        writeIdx.store(w + count, std::memory_order_release);
    }

    int read(float* dst, int maxCount) {
        uint32_t w = writeIdx.load(std::memory_order_acquire);
        uint32_t r = readIdx.load(std::memory_order_relaxed);
        uint32_t avail = w - r;
        int toRead = std::min(maxCount, static_cast<int>(avail));
        for (int i = 0; i < toRead; ++i) {
            dst[i] = data[(r + i) & kMask];
        }
        readIdx.store(r + toRead, std::memory_order_release);
        return toRead;
    }
};

struct NativeBiquad {
    float b0 = 1.f, b1 = 0.f, b2 = 0.f, a1 = 0.f, a2 = 0.f;
    float z1 = 0.f, z2 = 0.f;

    void reset() { z1 = 0.f; z2 = 0.f; }

    void configureHighPass(int sampleRate, float cutoffHz, float q = 0.707f) {
        double w0 = 2.0 * M_PI * cutoffHz / static_cast<double>(sampleRate);
        double cw = std::cos(w0);
        double alpha = std::sin(w0) / (2.0 * q);
        double a0 = 1.0 + alpha;
        b0 = static_cast<float>((1.0 + cw) * 0.5 / a0);
        b1 = static_cast<float>(-(1.0 + cw) / a0);
        b2 = b0;
        a1 = static_cast<float>((-2.0 * cw) / a0);
        a2 = static_cast<float>((1.0 - alpha) / a0);
    }

    void configurePeakingEq(int sampleRate, float centerHz, float q, float gainDb) {
        double A = std::pow(10.0, gainDb / 40.0);
        double w0 = 2.0 * M_PI * centerHz / static_cast<double>(sampleRate);
        double cw = std::cos(w0);
        double alpha = std::sin(w0) / (2.0 * q);
        double a0 = 1.0 + alpha / A;
        b0 = static_cast<float>((1.0 + alpha * A) / a0);
        b1 = static_cast<float>((-2.0 * cw) / a0);
        b2 = static_cast<float>((1.0 - alpha * A) / a0);
        a1 = static_cast<float>((-2.0 * cw) / a0);
        a2 = static_cast<float>((1.0 - alpha / A) / a0);
    }

    inline float process(float x) {
        float y = b0 * x + z1;
        z1 = b1 * x - a1 * y + z2;
        z2 = b2 * x - a2 * y;
        return y;
    }
};

// Native adaptive sinusoidal narrowband canceller (I/Q quadrature LMS at target tonal f0)
struct NarrowbandCanceller {
    std::atomic<float> targetFreqHz{0.0f};
    std::atomic<bool> enabled{false};
    float wCos = 0.0f;
    float wSin = 0.0f;
    double phase = 0.0;

    void reset() {
        wCos = 0.0f;
        wSin = 0.0f;
        phase = 0.0;
    }

    inline float process(float micSample, int sampleRate, float ceiling) {
        float f0 = targetFreqHz.load(std::memory_order_relaxed);
        if (!enabled.load(std::memory_order_relaxed) || f0 < 40.0f || f0 > 500.0f) {
            return 0.0f;
        }
        double dPhase = (2.0 * M_PI * static_cast<double>(f0)) / static_cast<double>(sampleRate);
        float c = static_cast<float>(std::cos(phase));
        float s = static_cast<float>(std::sin(phase));
        phase += dPhase;
        if (phase >= 2.0 * M_PI) phase -= 2.0 * M_PI;

        float estimate = wCos * c + wSin * s;
        float err = micSample - estimate;
        constexpr float mu = 0.008f;
        constexpr float leak = 0.9998f;
        wCos = std::clamp(wCos * leak + mu * err * c, -0.5f, 0.5f);
        wSin = std::clamp(wSin * leak + mu * err * s, -0.5f, 0.5f);

        float anti = -estimate;
        return std::clamp(static_cast<float>(std::tanh(anti * ceiling) * ceiling), -ceiling, ceiling);
    }
};

struct NativeEngineContext {
    AAudioApi api;
    AAudioStream* inputStream = nullptr;
    AAudioStream* outputStream = nullptr;

    static constexpr int kMaxCallbackFrames = 4096;
    float scratchInput[kMaxCallbackFrames]{};

    SpscRingBuffer analyzerRing;
    NativeBiquad dcBlocker;
    NativeBiquad rumbleHpf;
    NativeBiquad speechEq;
    NarrowbandCanceller narrowband;

    // Mode: 0=Silent/Analysis, 1=SafeMonitor, 2=AdaptiveAudio, 3=NarrowbandAnc
    std::atomic<int> dspMode{0};
    std::atomic<bool> feedbackGuardMute{true};
    std::atomic<bool> rumbleCutEnabled{true};
    std::atomic<bool> speechClarityEnabled{true};
    std::atomic<bool> ambientMixEnabled{true};
    std::atomic<float> outputCeiling{0.22f};
    std::atomic<bool> paused{false};
    std::atomic<bool> streamDisconnectDetected{false};

    // Chirp loopback probe state (preallocated)
    static constexpr int kProbeWindowMax = 24000;
    float probeChirp[2048]{};
    int probeChirpLen = 0;
    float probeCapture[kProbeWindowMax]{};
    int probeCaptureLen = 0;
    std::atomic<int> probeState{0}; // 0=idle, 1=running, 2=ready
    int probeOutCursor = 0;
    int probeRecCursor = 0;

    // Lock-free telemetry exported to Kotlin observer
    std::atomic<int32_t> sampleRate{48000};
    std::atomic<int32_t> framesPerBurst{256};
    std::atomic<int32_t> bufferSizeFrames{512};
    std::atomic<int32_t> bufferCapacityFrames{512};
    std::atomic<int32_t> sharingMode{AAUDIO_SHARING_MODE_SHARED};
    std::atomic<int32_t> performanceMode{0};
    std::atomic<int32_t> actualInputDeviceId{0};
    std::atomic<int32_t> actualOutputDeviceId{0};
    std::atomic<int32_t> prevOutputXRuns{0};
    std::atomic<int64_t> inputXRuns{0};
    std::atomic<int64_t> outputXRuns{0};
    std::atomic<int64_t> framesCaptured{0};
    std::atomic<int64_t> framesRendered{0};
    std::atomic<int64_t> callbackLastMicros{0};
    std::atomic<int64_t> callbackMaxMicros{0};
    std::atomic<int64_t> callbackAccumMicros{0};
    std::atomic<int64_t> callbackCount{0};
    std::atomic<float> inputRmsDbfs{-96.0f};
    std::atomic<float> inputPeakDbfs{-96.0f};
    std::atomic<float> outputRmsDbfs{-96.0f};
    std::atomic<float> measuredTimestampLatencyMs{-1.0f};

    static inline int64_t nowNanos() {
        timespec ts{};
        clock_gettime(CLOCK_MONOTONIC, &ts);
        return static_cast<int64_t>(ts.tv_sec) * 1000000000LL + ts.tv_nsec;
    }

    static void onError(AAudioStream*, void* userData, aaudio_result_t) {
        auto* ctx = static_cast<NativeEngineContext*>(userData);
        if (ctx) {
            ctx->streamDisconnectDetected.store(true, std::memory_order_release);
        }
    }

    static aaudio_data_callback_result_t onAudioData(
        AAudioStream* outStream,
        void* userData,
        void* audioData,
        int32_t numFrames
    ) {
        auto* ctx = static_cast<NativeEngineContext*>(userData);
        if (!ctx || !outStream || !ctx->inputStream) return AAUDIO_CALLBACK_RESULT_STOP;

        int64_t tStart = nowNanos();
        auto* out = static_cast<float*>(audioData);
        int32_t frames = std::min(numFrames, kMaxCallbackFrames);

        if (ctx->paused.load(std::memory_order_relaxed)) {
            std::fill(out, out + numFrames, 0.0f);
            return AAUDIO_CALLBACK_RESULT_CONTINUE;
        }

        aaudio_result_t readRes = ctx->api.streamRead(ctx->inputStream, ctx->scratchInput, frames, 0);
        int32_t validFrames = (readRes > 0) ? readRes : 0;
        if (validFrames < frames) {
            std::fill(ctx->scratchInput + validFrames, ctx->scratchInput + frames, 0.0f);
        }

        ctx->framesCaptured.fetch_add(validFrames, std::memory_order_relaxed);
        ctx->analyzerRing.write(ctx->scratchInput, frames);

        int sr = ctx->sampleRate.load(std::memory_order_relaxed);
        float ceiling = ctx->outputCeiling.load(std::memory_order_relaxed);
        bool muteOut = ctx->feedbackGuardMute.load(std::memory_order_relaxed);
        int mode = ctx->dspMode.load(std::memory_order_relaxed);

        // Handle deterministic loopback probe if requested
        int pState = ctx->probeState.load(std::memory_order_acquire);
        if (pState == 1) {
            for (int i = 0; i < frames; ++i) {
                out[i] = (ctx->probeOutCursor < ctx->probeChirpLen)
                             ? ctx->probeChirp[ctx->probeOutCursor++]
                             : 0.0f;
                if (ctx->probeRecCursor < ctx->probeCaptureLen) {
                    ctx->probeCapture[ctx->probeRecCursor++] = ctx->scratchInput[i];
                }
            }
            if (ctx->probeRecCursor >= ctx->probeCaptureLen) {
                ctx->probeState.store(2, std::memory_order_release);
            }
        } else if (muteOut || mode == 0) {
            std::fill(out, out + numFrames, 0.0f);
        } else if (mode == 1) {
            float g = std::min(ceiling, 0.25f);
            for (int i = 0; i < frames; ++i) {
                out[i] = std::clamp(ctx->scratchInput[i] * g, -g, g);
            }
        } else if (mode == 2) {
            if (!ctx->ambientMixEnabled.load(std::memory_order_relaxed)) {
                std::fill(out, out + numFrames, 0.0f);
            } else {
                bool rCut = ctx->rumbleCutEnabled.load(std::memory_order_relaxed);
                bool sBoost = ctx->speechClarityEnabled.load(std::memory_order_relaxed);
                for (int i = 0; i < frames; ++i) {
                    float s = ctx->dcBlocker.process(ctx->scratchInput[i]);
                    if (rCut) s = ctx->rumbleHpf.process(s);
                    if (sBoost) s = ctx->speechEq.process(s);
                    out[i] = std::clamp(static_cast<float>(std::tanh(s * ceiling) * ceiling), -ceiling, ceiling);
                }
            }
        } else if (mode == 3) {
            float cLim = std::min(ceiling, 0.20f);
            for (int i = 0; i < frames; ++i) {
                float clean = ctx->dcBlocker.process(ctx->scratchInput[i]);
                out[i] = ctx->narrowband.process(clean, sr, cLim);
            }
        } else {
            std::fill(out, out + numFrames, 0.0f);
        }

        if (numFrames > frames) {
            std::fill(out + frames, out + numFrames, 0.0f);
        }

        ctx->framesRendered.fetch_add(numFrames, std::memory_order_relaxed);

        // Lightweight level metering & XRun-adaptive buffer tuning
        double inSumSq = 0.0, outSumSq = 0.0;
        float peak = 0.0f;
        for (int i = 0; i < frames; ++i) {
            float si = ctx->scratchInput[i];
            float so = out[i];
            inSumSq += si * si;
            outSumSq += so * so;
            float a = std::fabs(si);
            if (a > peak) peak = a;
        }
        float inRms = static_cast<float>(std::sqrt(inSumSq / std::max(1, frames)));
        float outRms = static_cast<float>(std::sqrt(outSumSq / std::max(1, frames)));
        ctx->inputRmsDbfs.store(inRms > 1e-5f ? std::max(-96.0f, 20.0f * std::log10(inRms)) : -96.0f, std::memory_order_relaxed);
        ctx->inputPeakDbfs.store(peak > 1e-5f ? std::max(-96.0f, 20.0f * std::log10(peak)) : -96.0f, std::memory_order_relaxed);
        ctx->outputRmsDbfs.store(outRms > 1e-5f ? std::max(-96.0f, 20.0f * std::log10(outRms)) : -96.0f, std::memory_order_relaxed);

        if (ctx->api.streamGetXRunCount) {
            int32_t outXRuns = ctx->api.streamGetXRunCount(outStream);
            int32_t inXRuns = ctx->api.streamGetXRunCount(ctx->inputStream);
            ctx->outputXRuns.store(outXRuns, std::memory_order_relaxed);
            ctx->inputXRuns.store(inXRuns, std::memory_order_relaxed);
            if (ctx->api.streamSetBufferSizeInFrames) {
                int32_t prev = ctx->prevOutputXRuns.load(std::memory_order_relaxed);
                if (outXRuns > prev) {
                    ctx->prevOutputXRuns.store(outXRuns, std::memory_order_relaxed);
                    int32_t burst = ctx->framesPerBurst.load(std::memory_order_relaxed);
                    int32_t curBuf = ctx->api.streamGetBufferSizeInFrames(outStream);
                    int32_t cap = ctx->api.streamGetBufferCapacityInFrames ? ctx->api.streamGetBufferCapacityInFrames(outStream) : curBuf;
                    if (curBuf + burst <= cap) {
                        int32_t newBuf = ctx->api.streamSetBufferSizeInFrames(outStream, curBuf + burst);
                        ctx->bufferSizeFrames.store(newBuf, std::memory_order_relaxed);
                    }
                }
            }
        }

        // Frame-aligned AAudio timestamp round-trip latency estimation
        if (ctx->api.streamGetTimestamp && ctx->api.streamGetFramesRead && ctx->api.streamGetFramesWritten) {
            int64_t inPos = 0, inTime = 0, outPos = 0, outTime = 0;
            if (ctx->api.streamGetTimestamp(ctx->inputStream, CLOCK_MONOTONIC, &inPos, &inTime) == AAUDIO_OK &&
                ctx->api.streamGetTimestamp(outStream, CLOCK_MONOTONIC, &outPos, &outTime) == AAUDIO_OK) {
                int64_t framesWritten = ctx->api.streamGetFramesWritten(outStream);
                int64_t framesRead = ctx->api.streamGetFramesRead(ctx->inputStream);
                double outQueueSec = static_cast<double>(framesWritten - outPos) / std::max(1, sr);
                double inQueueSec = static_cast<double>(inPos - framesRead);
                double inLatMs = std::max(0.0, static_cast<double>(ctx->framesPerBurst.load(std::memory_order_relaxed)) / sr * 1000.0);
                double outLatMs = std::max(0.0, outQueueSec * 1000.0);
                float totalMs = static_cast<float>(inLatMs + outLatMs);
                if (totalMs > 1.0f && totalMs < 400.0f && inQueueSec >= -sr) {
                    ctx->measuredTimestampLatencyMs.store(totalMs, std::memory_order_relaxed);
                }
            }
        }

        int64_t elapsedUs = (nowNanos() - tStart) / 1000LL;
        ctx->callbackLastMicros.store(elapsedUs, std::memory_order_relaxed);
        int64_t prevMax = ctx->callbackMaxMicros.load(std::memory_order_relaxed);
        if (elapsedUs > prevMax) {
            ctx->callbackMaxMicros.store(elapsedUs, std::memory_order_relaxed);
        }

        return AAUDIO_CALLBACK_RESULT_CONTINUE;
    }
};

NativeEngineContext* fromHandle(jlong h) {
    return reinterpret_cast<NativeEngineContext*>(h);
}

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_example_audioengine_NativeAAudioBridge_nativeIsSupported(JNIEnv*, jobject) {
    AAudioApi api;
    return api.load() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL
Java_com_example_audioengine_NativeAAudioBridge_nativeStart(
    JNIEnv*,
    jobject,
    jint preferredSampleRateHz,
    jint inputDeviceId,
    jint outputDeviceId,
    jboolean preferUnprocessed,
    jboolean preferExclusive
) {
    auto* ctx = new NativeEngineContext();
    if (!ctx->api.load()) {
        delete ctx;
        return 0L;
    }

    // 1. Open Output Stream first (master callback stream)
    AAudioStreamBuilder* outBuilder = nullptr;
    if (ctx->api.createStreamBuilder(&outBuilder) != AAUDIO_OK || !outBuilder) {
        delete ctx;
        return 0L;
    }
    ctx->api.builderSetDirection(outBuilder, AAUDIO_DIRECTION_OUTPUT);
    if (outputDeviceId > 0 && ctx->api.builderSetDeviceId) {
        ctx->api.builderSetDeviceId(outBuilder, outputDeviceId);
    }
    if (preferredSampleRateHz > 0) {
        ctx->api.builderSetSampleRate(outBuilder, preferredSampleRateHz);
    }
    ctx->api.builderSetChannelCount(outBuilder, 1);
    ctx->api.builderSetFormat(outBuilder, AAUDIO_FORMAT_PCM_FLOAT);
    ctx->api.builderSetPerformanceMode(outBuilder, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
    ctx->api.builderSetSharingMode(
        outBuilder,
        preferExclusive ? AAUDIO_SHARING_MODE_EXCLUSIVE : AAUDIO_SHARING_MODE_SHARED);
    if (ctx->api.builderSetUsage) ctx->api.builderSetUsage(outBuilder, AAUDIO_USAGE_MEDIA);
    if (ctx->api.builderSetContentType) ctx->api.builderSetContentType(outBuilder, AAUDIO_CONTENT_TYPE_MUSIC);
    ctx->api.builderSetDataCallback(outBuilder, NativeEngineContext::onAudioData, ctx);
    if (ctx->api.builderSetErrorCallback) {
        ctx->api.builderSetErrorCallback(outBuilder, NativeEngineContext::onError, ctx);
    }

    aaudio_result_t outRes = ctx->api.builderOpenStream(outBuilder, &ctx->outputStream);
    ctx->api.builderDelete(outBuilder);
    if (outRes != AAUDIO_OK || !ctx->outputStream) {
        delete ctx;
        return 0L;
    }

    int32_t negotiatedRate = ctx->api.streamGetSampleRate(ctx->outputStream);
    int32_t burst = ctx->api.streamGetFramesPerBurst ? ctx->api.streamGetFramesPerBurst(ctx->outputStream) : 256;
    if (ctx->api.streamGetBufferCapacityInFrames) {
        ctx->bufferCapacityFrames.store(ctx->api.streamGetBufferCapacityInFrames(ctx->outputStream), std::memory_order_relaxed);
    }
    if (ctx->api.streamSetBufferSizeInFrames) {
        int32_t doubleBurst = ctx->api.streamSetBufferSizeInFrames(ctx->outputStream, burst * 2);
        ctx->bufferSizeFrames.store(doubleBurst, std::memory_order_relaxed);
    } else if (ctx->api.streamGetBufferSizeInFrames) {
        ctx->bufferSizeFrames.store(ctx->api.streamGetBufferSizeInFrames(ctx->outputStream), std::memory_order_relaxed);
    }

    ctx->sampleRate.store(negotiatedRate, std::memory_order_relaxed);
    ctx->framesPerBurst.store(burst, std::memory_order_relaxed);
    if (ctx->api.streamGetSharingMode) {
        ctx->sharingMode.store(ctx->api.streamGetSharingMode(ctx->outputStream), std::memory_order_relaxed);
    }
    if (ctx->api.streamGetPerformanceMode) {
        ctx->performanceMode.store(ctx->api.streamGetPerformanceMode(ctx->outputStream), std::memory_order_relaxed);
    }
    if (ctx->api.streamGetDeviceId) {
        ctx->actualOutputDeviceId.store(ctx->api.streamGetDeviceId(ctx->outputStream), std::memory_order_relaxed);
    }

    // 2. Open Input Stream locked to exact output sample rate
    AAudioStreamBuilder* inBuilder = nullptr;
    if (ctx->api.createStreamBuilder(&inBuilder) != AAUDIO_OK || !inBuilder) {
        ctx->api.streamClose(ctx->outputStream);
        delete ctx;
        return 0L;
    }
    ctx->api.builderSetDirection(inBuilder, AAUDIO_DIRECTION_INPUT);
    if (inputDeviceId > 0 && ctx->api.builderSetDeviceId) {
        ctx->api.builderSetDeviceId(inBuilder, inputDeviceId);
    }
    ctx->api.builderSetSampleRate(inBuilder, negotiatedRate);
    ctx->api.builderSetChannelCount(inBuilder, 1);
    ctx->api.builderSetFormat(inBuilder, AAUDIO_FORMAT_PCM_FLOAT);
    ctx->api.builderSetPerformanceMode(inBuilder, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
    ctx->api.builderSetSharingMode(
        inBuilder,
        preferExclusive ? AAUDIO_SHARING_MODE_EXCLUSIVE : AAUDIO_SHARING_MODE_SHARED);
    if (ctx->api.builderSetInputPreset) {
        ctx->api.builderSetInputPreset(
            inBuilder,
            preferUnprocessed ? AAUDIO_INPUT_PRESET_UNPROCESSED : AAUDIO_INPUT_PRESET_VOICE_RECOGNITION);
    }

    aaudio_result_t inRes = ctx->api.builderOpenStream(inBuilder, &ctx->inputStream);
    ctx->api.builderDelete(inBuilder);
    if (inRes != AAUDIO_OK || !ctx->inputStream) {
        ctx->api.streamClose(ctx->outputStream);
        delete ctx;
        return 0L;
    }
    if (ctx->api.streamGetDeviceId) {
        ctx->actualInputDeviceId.store(ctx->api.streamGetDeviceId(ctx->inputStream), std::memory_order_relaxed);
    }

    ctx->dcBlocker.configureHighPass(negotiatedRate, 24.0f);
    ctx->rumbleHpf.configureHighPass(negotiatedRate, 120.0f);
    ctx->speechEq.configurePeakingEq(negotiatedRate, 2200.0f, 1.1f, 4.5f);

    if (ctx->api.streamRequestStart(ctx->inputStream) != AAUDIO_OK ||
        ctx->api.streamRequestStart(ctx->outputStream) != AAUDIO_OK) {
        ctx->api.streamClose(ctx->inputStream);
        ctx->api.streamClose(ctx->outputStream);
        delete ctx;
        return 0L;
    }

    LOGI("AAudio duplex started: %d Hz, burst=%d, sharing=%d, perf=%d",
         negotiatedRate, burst, ctx->sharingMode.load(), ctx->performanceMode.load());
    return reinterpret_cast<jlong>(ctx);
}

JNIEXPORT void JNICALL
Java_com_example_audioengine_NativeAAudioBridge_nativeStop(JNIEnv*, jobject, jlong handle) {
    auto* ctx = fromHandle(handle);
    if (!ctx) return;
    if (ctx->outputStream) {
        ctx->api.streamRequestStop(ctx->outputStream);
        ctx->api.streamClose(ctx->outputStream);
        ctx->outputStream = nullptr;
    }
    if (ctx->inputStream) {
        ctx->api.streamRequestStop(ctx->inputStream);
        ctx->api.streamClose(ctx->inputStream);
        ctx->inputStream = nullptr;
    }
    delete ctx;
}

JNIEXPORT void JNICALL
Java_com_example_audioengine_NativeAAudioBridge_nativeSetPaused(JNIEnv*, jobject, jlong handle, jboolean paused) {
    auto* ctx = fromHandle(handle);
    if (!ctx) return;
    ctx->paused.store(paused == JNI_TRUE, std::memory_order_release);
}

JNIEXPORT void JNICALL
Java_com_example_audioengine_NativeAAudioBridge_nativeConfigureDsp(
    JNIEnv*,
    jobject,
    jlong handle,
    jint mode,
    jboolean feedbackGuardMute,
    jboolean rumbleCut,
    jboolean speechClarity,
    jboolean ambientMix,
    jfloat outputCeiling,
    jfloat narrowbandTargetHz,
    jboolean narrowbandEnabled
) {
    auto* ctx = fromHandle(handle);
    if (!ctx) return;
    ctx->dspMode.store(mode, std::memory_order_relaxed);
    ctx->feedbackGuardMute.store(feedbackGuardMute == JNI_TRUE, std::memory_order_relaxed);
    ctx->rumbleCutEnabled.store(rumbleCut == JNI_TRUE, std::memory_order_relaxed);
    ctx->speechClarityEnabled.store(speechClarity == JNI_TRUE, std::memory_order_relaxed);
    ctx->ambientMixEnabled.store(ambientMix == JNI_TRUE, std::memory_order_relaxed);
    ctx->outputCeiling.store(std::clamp(outputCeiling, 0.0f, 0.35f), std::memory_order_relaxed);
    ctx->narrowband.targetFreqHz.store(narrowbandTargetHz, std::memory_order_relaxed);
    ctx->narrowband.enabled.store(narrowbandEnabled == JNI_TRUE, std::memory_order_relaxed);
}

JNIEXPORT jint JNICALL
Java_com_example_audioengine_NativeAAudioBridge_nativeReadAnalyzerSamples(
    JNIEnv* env, jobject, jlong handle, jfloatArray dest, jint maxCount) {
    auto* ctx = fromHandle(handle);
    if (!ctx || !dest || maxCount <= 0) return 0;
    jsize len = env->GetArrayLength(dest);
    int toRead = std::min(static_cast<int>(len), static_cast<int>(maxCount));
    float temp[2048];
    toRead = std::min(toRead, 2048);
    int read = ctx->analyzerRing.read(temp, toRead);
    if (read > 0) {
        env->SetFloatArrayRegion(dest, 0, read, temp);
    }
    return read;
}

JNIEXPORT void JNICALL
Java_com_example_audioengine_NativeAAudioBridge_nativeStartLoopbackProbe(
    JNIEnv* env, jobject, jlong handle, jfloatArray chirp, jint captureWindowLen) {
    auto* ctx = fromHandle(handle);
    if (!ctx || !chirp) return;
    jsize len = std::min<jsize>(env->GetArrayLength(chirp), 2048);
    env->GetFloatArrayRegion(chirp, 0, len, ctx->probeChirp);
    ctx->probeChirpLen = len;
    ctx->probeCaptureLen = std::min<int>(captureWindowLen, NativeEngineContext::kProbeWindowMax);
    ctx->probeOutCursor = 0;
    ctx->probeRecCursor = 0;
    ctx->probeState.store(1, std::memory_order_release);
}

JNIEXPORT jint JNICALL
Java_com_example_audioengine_NativeAAudioBridge_nativePollLoopbackCapture(
    JNIEnv* env, jobject, jlong handle, jfloatArray dest) {
    auto* ctx = fromHandle(handle);
    if (!ctx || !dest) return 0;
    if (ctx->probeState.load(std::memory_order_acquire) != 2) return 0;
    int len = std::min<int>(env->GetArrayLength(dest), ctx->probeCaptureLen);
    env->SetFloatArrayRegion(dest, 0, len, ctx->probeCapture);
    ctx->probeState.store(0, std::memory_order_release);
    return len;
}

JNIEXPORT void JNICALL
Java_com_example_audioengine_NativeAAudioBridge_nativeReadTelemetry(
    JNIEnv* env, jobject, jlong handle, jlongArray intOut, jfloatArray floatOut) {
    auto* ctx = fromHandle(handle);
    if (!ctx) return;
    int64_t cbCount = ctx->callbackCount.load(std::memory_order_relaxed);
    int64_t cbAvgUs = cbCount > 0 ? (ctx->callbackAccumMicros.load(std::memory_order_relaxed) / cbCount) : 0;
    jlong ints[16] = {
        ctx->sampleRate.load(std::memory_order_relaxed),
        ctx->framesPerBurst.load(std::memory_order_relaxed),
        ctx->bufferSizeFrames.load(std::memory_order_relaxed),
        ctx->sharingMode.load(std::memory_order_relaxed),
        ctx->performanceMode.load(std::memory_order_relaxed),
        ctx->actualInputDeviceId.load(std::memory_order_relaxed),
        ctx->actualOutputDeviceId.load(std::memory_order_relaxed),
        ctx->inputXRuns.load(std::memory_order_relaxed),
        ctx->outputXRuns.load(std::memory_order_relaxed),
        static_cast<jlong>(ctx->analyzerRing.overruns.load(std::memory_order_relaxed)),
        ctx->framesCaptured.load(std::memory_order_relaxed),
        ctx->framesRendered.load(std::memory_order_relaxed),
        cbAvgUs,
        ctx->callbackMaxMicros.load(std::memory_order_relaxed),
        ctx->bufferCapacityFrames.load(std::memory_order_relaxed),
        ctx->streamDisconnectDetected.load(std::memory_order_acquire) ? 1L : 0L,
    };
    jfloat floats[5] = {
        ctx->inputRmsDbfs.load(std::memory_order_relaxed),
        ctx->inputPeakDbfs.load(std::memory_order_relaxed),
        ctx->outputRmsDbfs.load(std::memory_order_relaxed),
        ctx->measuredTimestampLatencyMs.load(std::memory_order_relaxed),
        static_cast<jfloat>(ctx->callbackLastMicros.load(std::memory_order_relaxed)),
    };
    env->SetLongArrayRegion(intOut, 0, 16, ints);
    env->SetFloatArrayRegion(floatOut, 0, 5, floats);
}

} // extern "C"
