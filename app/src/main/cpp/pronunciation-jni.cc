#include <dlfcn.h>
#include <jni.h>

#include <cstdint>
#include <memory>
#include <string>
#include <vector>

#include "onnxruntime_cxx_api.h"
#include "pronunciada/csrc/pronunciation-scorer.h"

namespace {
using pronunciada::PronunciationScorer;
constexpr int kRate = 16000;

// The Java runtime has loaded the AAR. Keep a reference for the lifetime of
// the shared OrtApi function table, including when all scorers are closed.
bool InitRuntime() {
  static const bool ready = [] {
    void *library = dlopen("libonnxruntime.so", RTLD_NOW | RTLD_LOCAL);
    if (!library) return false;
    const auto get_base = reinterpret_cast<decltype(&OrtGetApiBase)>(
        dlsym(library, "OrtGetApiBase"));
    const OrtApiBase *base = get_base ? get_base() : nullptr;
    const OrtApi *api = base ? base->GetApi(ORT_API_VERSION) : nullptr;
    if (!api) {
      dlclose(library);
      return false;
    }
    Ort::InitApi(api);
    return true;
  }();
  return ready;
}

void Fail(JNIEnv *env, const char *message) {
  if (env->ExceptionCheck()) return;
  jclass type = env->FindClass("java/io/IOException");
  if (type) env->ThrowNew(type, message);
}

struct Audio {
  explicit Audio(jsize count) : samples(count) {}
  ~Audio() {
    volatile float *p = samples.data();
    for (size_t i = 0; i < samples.size(); ++i) p[i] = 0;
  }
  std::vector<float> samples;
};
}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_chaiciji_app_PronunciationEngine_nativeCreate(
    JNIEnv *env, jclass, jobject model, jobject bundle) {
  try {
    const auto model_size = env->GetDirectBufferCapacity(model);
    const auto bundle_size = env->GetDirectBufferCapacity(bundle);
    if (model_size <= 0 || bundle_size <= 0 || !InitRuntime()) {
      Fail(env, "Pronunciation runtime unavailable");
      return 0;
    }
    pronunciada::PronunciationScorerConfig config;
    config.num_threads = 2;
    config.lead_in = 0;
    config.provider = "cpu";
    auto scorer = PronunciationScorer::Create(
        env->GetDirectBufferAddress(model), static_cast<size_t>(model_size),
        env->GetDirectBufferAddress(bundle), static_cast<size_t>(bundle_size), config);
    if (scorer && scorer->Language() == "en") {
      return reinterpret_cast<jlong>(scorer.release());
    }
  } catch (...) {
    // Preserve pending JVM exceptions. No C++ exception may leave JNI.
  }
  Fail(env, "Unable to load English scoring models");
  return 0;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_chaiciji_app_PronunciationEngine_nativeScore(
    JNIEnv *env, jclass, jlong handle, jbyteArray target, jshortArray pcm) {
  try {
    const auto *scorer = reinterpret_cast<PronunciationScorer *>(handle);
    const jsize count = pcm ? env->GetArrayLength(pcm) : 0;
    const jsize length = target ? env->GetArrayLength(target) : 0;
    if (!scorer || count <= 0 || count > 8 * kRate || length <= 0 || length > 65536) {
      Fail(env, "Invalid pronunciation request");
      return nullptr;
    }
    std::string json(length, '\0');
    env->GetByteArrayRegion(target, 0, length, reinterpret_cast<jbyte *>(json.data()));
    if (env->ExceptionCheck()) return nullptr;

    Audio audio(count);
    jshort *input = env->GetShortArrayElements(pcm, nullptr);
    if (!input) return nullptr;
    for (jsize i = 0; i < count; ++i) audio.samples[i] = input[i] / 32768.0f;
    env->ReleaseShortArrayElements(pcm, input, JNI_ABORT);

    auto result = scorer->Score(audio.samples.data(), count, kRate, json, 0.5f);
    if (!result.error.empty()) {
      Fail(env, "Unable to score this recording");
      return nullptr;
    }
    // Both the target and the result use standard UTF-8, not JNI modified UTF-8.
    const std::string output = result.ToJson();
    const auto size = static_cast<jsize>(output.size());
    auto bytes = env->NewByteArray(size);
    if (bytes) {
      env->SetByteArrayRegion(bytes, 0, size,
                              reinterpret_cast<const jbyte *>(output.data()));
    }
    return bytes;
  } catch (...) {
    Fail(env, "English scoring failed");
    return nullptr;
  }
}

extern "C" JNIEXPORT void JNICALL
Java_com_chaiciji_app_PronunciationEngine_nativeClose(JNIEnv *, jclass, jlong handle) {
  delete reinterpret_cast<PronunciationScorer *>(handle);
}
