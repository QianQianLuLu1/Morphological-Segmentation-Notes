// pronunciada/csrc/pronunciation-acoustic-model.cc
//
// Copyright (c)  2026  Moglearn

#include "pronunciada/csrc/pronunciation-acoustic-model.h"

#include <algorithm>
#include <array>
#include <cmath>
#include <cstring>
#include <stdexcept>

#include "kaldi-native-fbank/csrc/online-feature.h"
#include "onnxruntime_cxx_api.h"  // NOLINT
#include "pronunciada/csrc/pronunciation-math.h"

namespace pronunciada {

namespace {

constexpr int32_t kNumMelBins = 80;
constexpr int32_t kMinFbankFrames = 9;        // fewer: padded with silence
constexpr float kSilenceFeat = -15.942384719848633f;  // log-mel of silence
constexpr int32_t kEdgeFrame = 320;           // 20 ms

// (20 ms frames of non-speech before the speech, after it, frames in the
// clip); false for an empty or digitally silent clip.
bool SpeechFrames(const float *wav, int32_t len, const EdgePadOptions &o,
                  int32_t *lead, int32_t *trail, int32_t *frames) {
  int32_t n = len / kEdgeFrame;
  if (n == 0) return false;
  std::vector<double> db(n), x(kEdgeFrame);
  for (int32_t i = 0; i != n; ++i) {
    for (int32_t k = 0; k != kEdgeFrame; ++k) x[k] = wav[i * kEdgeFrame + k];
    double mean = SumPairwise(x) / kEdgeFrame;
    for (double &v : x) {
      v -= mean;
      v = v * v;
    }
    db[i] = 10.0 * std::log10(SumPairwise(x) / kEdgeFrame + 1e-12);
  }
  double p95 = Quantile(db, 0.95);
  if (p95 < -90) return false;
  // background noise: the quietest 60 ms
  double floor = kInf;
  if (n >= 3) {
    const double k = 1.0 / 3;
    for (int32_t i = 0; i + 2 < n; ++i) {
      floor = std::min(floor, db[i] * k + db[i + 1] * k + db[i + 2] * k);
    }
  } else {
    floor = *std::min_element(db.begin(), db.end());
  }
  double thr = std::min(std::max(p95 - o.rel_db, floor + o.noise_db), p95 - 6.0);
  int32_t first = -1, last = -1;
  for (int32_t i = 0; i != n; ++i) {
    if (db[i] >= thr) {
      if (first < 0) first = i;
      last = i;
    }
  }
  if (first < 0) return false;
  *lead = first;
  *trail = n - 1 - last;
  *frames = n;
  return true;
}

int32_t NumOutputFrames(int32_t num_fbank_frames) {
  return std::max((std::max(num_fbank_frames, kMinFbankFrames) - 7) / 2, 0);
}

}  // namespace

void EdgePad(const float *samples, int32_t n, const EdgePadOptions &o,
             int32_t *before, int32_t *after) {
  *before = *after = 0;
  double per_s = static_cast<double>(AcousticModel::kSampleRate) / kEdgeFrame;
  int32_t want = static_cast<int32_t>(std::nearbyint(o.target_s * per_s));
  if (want <= 0) return;
  int32_t lead = 0, trail = 0, frames = 0;
  if (!SpeechFrames(samples, n, o, &lead, &trail, &frames)) return;
  int32_t trig = static_cast<int32_t>(std::nearbyint(o.trigger_s * per_s));
  if (lead < std::min(trig, want)) *before = want - lead;
  if (trail < std::min(trig, want)) *after = want - trail;
}

std::vector<float> ComputeFbank(const float *samples, int32_t n,
                                int32_t *num_frames) {
  knf::FbankOptions opts;
  opts.frame_opts.samp_freq = AcousticModel::kSampleRate;
  opts.frame_opts.frame_shift_ms = 10.0f;
  opts.frame_opts.frame_length_ms = 25.0f;
  opts.frame_opts.dither = 0.0f;
  opts.frame_opts.preemph_coeff = 0.97f;
  opts.frame_opts.remove_dc_offset = true;
  opts.frame_opts.window_type = "povey";
  opts.frame_opts.round_to_power_of_two = true;
  opts.frame_opts.snip_edges = false;
  opts.mel_opts.num_bins = kNumMelBins;
  opts.mel_opts.low_freq = 20.0f;
  opts.mel_opts.high_freq = -400.0f;
  opts.use_energy = false;
  opts.use_power = true;
  opts.use_log_fbank = true;
  knf::OnlineFbank fbank(opts);
  fbank.AcceptWaveform(AcousticModel::kSampleRate, samples, n);
  fbank.InputFinished();
  int32_t T = fbank.NumFramesReady();
  int32_t rows = std::max(T, kMinFbankFrames);
  std::vector<float> out(static_cast<size_t>(rows) * kNumMelBins, kSilenceFeat);
  for (int32_t i = 0; i != T; ++i) {
    std::memcpy(&out[static_cast<size_t>(i) * kNumMelBins], fbank.GetFrame(i),
                sizeof(float) * kNumMelBins);
  }
  *num_frames = rows;
  return out;
}

class AcousticModel::Impl {
 public:
  Impl() : env_(ORT_LOGGING_LEVEL_ERROR, "pronunciada") {}

  void Init(const std::string *path, const void *data, size_t n,
            int32_t num_threads) {
    Ort::SessionOptions so;
    so.SetLogSeverityLevel(3);
    // one preallocated block per input shape otherwise: every clip length is
    // a new shape
    so.DisableMemPattern();
    if (num_threads > 0) {
      so.SetIntraOpNumThreads(num_threads);
      so.SetInterOpNumThreads(1);
    }
    if (path) {
#ifdef _WIN32
      // ONNX Runtime takes a wide-character path on Windows
      std::wstring wide(path->begin(), path->end());
      sess_ = std::make_unique<Ort::Session>(env_, wide.c_str(), so);
#else
      sess_ = std::make_unique<Ort::Session>(env_, path->c_str(), so);
#endif
    } else {
      sess_ = std::make_unique<Ort::Session>(env_, data, n, so);
    }
    Ort::AllocatorWithDefaultOptions alloc;
    for (size_t i = 0; i != sess_->GetOutputCount(); ++i) {
      outputs_.push_back(sess_->GetOutputNameAllocated(i, alloc).get());
      if (outputs_.back() == "log_probs") {
        std::vector<int64_t> shape =
            sess_->GetOutputTypeInfo(i).GetTensorTypeAndShapeInfo().GetShape();
        if (!shape.empty() && shape.back() > 0) {
          vocab_ = static_cast<int32_t>(shape.back());
        }
      }
    }
  }

  int32_t Vocab() const { return vocab_; }

  bool HasOutput(const std::string &name) const {
    return std::find(outputs_.begin(), outputs_.end(), name) != outputs_.end();
  }

  ModelOutput Forward(const ModelRun &run, const std::vector<std::string> &extra) const {
    int32_t rows = NumOutputFrames(run.num_fbank);
    if (rows <= kMaxRows) return Hear(run, extra);
    // The speech model takes 20 s at a time. A longer recording is heard in
    // windows of 10 s with 2 s more on each side, as in Python.
    ModelOutput out;
    for (int32_t at = 0; at < rows;) {
      int32_t end = rows - at <= kWindowRows + kContextRows ? rows : at + kWindowRows;
      int32_t a = std::max(0, at - kContextRows), b = std::min(rows, end + kContextRows);
      ModelRun part;
      part.num_fbank = std::min(run.num_fbank, 2 * b + 7) - 2 * a;
      const float *from = run.features.data() + static_cast<size_t>(2 * a) * kNumMelBins;
      part.features.assign(from, from + static_cast<size_t>(part.num_fbank) * kNumMelBins);
      ModelOutput o = Hear(part, extra);
      if (o.num_frames < end - a) {
        throw std::runtime_error("the model gave fewer rows than its input has");
      }
      auto append = [&](const std::vector<float> &v, int32_t dim, std::vector<float> *to) {
        to->insert(to->end(), v.begin() + static_cast<size_t>(at - a) * dim,
                   v.begin() + static_cast<size_t>(end - a) * dim);
      };
      append(o.log_probs, o.vocab, &out.log_probs);
      out.vocab = o.vocab;
      for (const auto &kv : o.layers) {
        int32_t dim = o.layer_dim.at(kv.first);
        append(kv.second, dim, &out.layers[kv.first]);
        out.layer_dim[kv.first] = dim;
      }
      at = end;
    }
    out.num_frames = rows;
    return out;
  }

 private:
  static constexpr int32_t kMaxRows = 1000, kWindowRows = 500, kContextRows = 100;

  ModelOutput Hear(const ModelRun &run, const std::vector<std::string> &extra) const {
    auto mem = Ort::MemoryInfo::CreateCpu(OrtDeviceAllocator, OrtMemTypeDefault);
    std::array<int64_t, 3> shape = {1, run.num_fbank, kNumMelBins};
    int64_t len = run.num_fbank;
    std::array<int64_t, 1> len_shape = {1};
    std::vector<float> feats = run.features;
    std::array<Ort::Value, 2> inputs = {
        Ort::Value::CreateTensor<float>(mem, feats.data(), feats.size(),
                                        shape.data(), shape.size()),
        Ort::Value::CreateTensor<int64_t>(mem, &len, 1, len_shape.data(), 1)};
    const char *input_names[] = {"x", "x_lens"};
    std::vector<const char *> names = {"log_probs", "log_probs_len"};
    for (const std::string &e : extra) names.push_back(e.c_str());
    auto res = sess_->Run(Ort::RunOptions{nullptr}, input_names, inputs.data(),
                          2, names.data(), names.size());
    ModelOutput out;
    std::vector<int64_t> lp_shape = res[0].GetTensorTypeAndShapeInfo().GetShape();
    if (lp_shape.size() != 3 || lp_shape[1] < 0 || lp_shape[2] <= 0) {
      throw std::runtime_error("the model's log_probs output is not [1, frames, vocab]");
    }
    out.vocab = static_cast<int32_t>(lp_shape[2]);
    int64_t frames = res[1].GetTensorData<int64_t>()[0];
    if (frames < 0 || frames > lp_shape[1]) {
      throw std::runtime_error("the model's log_probs_len does not fit its log_probs");
    }
    out.num_frames = static_cast<int32_t>(frames);
    const float *lp = res[0].GetTensorData<float>();
    out.log_probs.assign(lp, lp + static_cast<size_t>(out.num_frames) * out.vocab);
    for (size_t k = 0; k != extra.size(); ++k) {
      // [T, 1, C] or [1, T, C]: either way the frames are consecutive rows
      int32_t dim = static_cast<int32_t>(res[2 + k].GetTensorTypeAndShapeInfo().GetShape().back());
      const float *v = res[2 + k].GetTensorData<float>();
      out.layers[extra[k]].assign(v, v + static_cast<size_t>(out.num_frames) * dim);
      out.layer_dim[extra[k]] = dim;
    }
    return out;
  }

  Ort::Env env_;
  std::unique_ptr<Ort::Session> sess_;
  std::vector<std::string> outputs_;
  int32_t vocab_ = 0;
};

AcousticModel::AcousticModel() : impl_(std::make_unique<Impl>()) {}

AcousticModel::~AcousticModel() = default;

std::unique_ptr<AcousticModel> AcousticModel::Create(const std::string &path,
                                                     int32_t num_threads,
                                                     std::string *error) {
  auto m = std::unique_ptr<AcousticModel>(new AcousticModel);
  try {
    m->impl_->Init(&path, nullptr, 0, num_threads);
  } catch (const std::exception &e) {
    if (error) *error = std::string("cannot load the model: ") + e.what();
    return nullptr;
  }
  return m;
}

std::unique_ptr<AcousticModel> AcousticModel::Create(const void *data, size_t n,
                                                     int32_t num_threads,
                                                     std::string *error) {
  auto m = std::unique_ptr<AcousticModel>(new AcousticModel);
  try {
    m->impl_->Init(nullptr, data, n, num_threads);
  } catch (const std::exception &e) {
    if (error) *error = std::string("cannot load the model: ") + e.what();
    return nullptr;
  }
  return m;
}

int32_t AcousticModel::Vocab() const { return impl_->Vocab(); }

bool AcousticModel::HasOutput(const std::string &name) const {
  return impl_->HasOutput(name);
}

namespace {

double Rms(const float *x, int32_t n) {
  std::vector<double> sq(n);
  for (int32_t i = 0; i != n; ++i) sq[i] = static_cast<double>(x[i]) * x[i];
  return n ? std::sqrt(SumPairwise(sq) / n) : 0.0;
}

}  // namespace

ModelPlan AcousticModel::Plan(const float *samples, int32_t n, const EdgePadOptions &pad,
                              const CarrierOptions *carriers) {
  ModelPlan plan;
  plan.fbank = ComputeFbank(samples, n, &plan.num_fbank);
  int32_t before = 0, after = 0;
  EdgePad(samples, n, pad, &before, &after);
  int32_t n_out = NumOutputFrames(plan.num_fbank);
  int32_t lead = 0, trail = 0, frames = 0;
  if (carriers && !carriers->recordings.empty() &&
      SpeechFrames(samples, n, pad, &lead, &trail, &frames) &&
      (frames - lead - trail) * static_cast<double>(kEdgeFrame) / kSampleRate <=
          carriers->max_speech_s) {
    // each carrier at the clip's own speech level, then a gap, the clip and
    // the trailing pad; its frames are dropped from the output
    double ra = Rms(samples + lead * kEdgeFrame, (frames - trail - lead) * kEdgeFrame);
    int32_t gap = std::max(before, static_cast<int32_t>(std::nearbyint(
                                       carriers->gap_s * kSampleRate / kEdgeFrame)));
    for (const std::vector<float> &rec : carriers->recordings) {
      std::vector<float> car = rec;
      int32_t cl = 0, ct = 0, cn = 0;
      if (ra > 0 && SpeechFrames(car.data(), car.size(), pad, &cl, &ct, &cn)) {
        double rb = Rms(car.data() + cl * kEdgeFrame, (cn - ct - cl) * kEdgeFrame);
        if (rb > 0) {
          for (float &v : car) {
            v = std::min(std::max(static_cast<float>(v * (ra / rb)), -1.0f), 1.0f);
          }
        }
      }
      std::vector<float> x(car);
      x.resize(car.size() + static_cast<size_t>(gap) * kEdgeFrame, 0.0f);
      ModelRun run;
      run.skip = static_cast<int32_t>(x.size()) / kEdgeFrame;
      run.keep = n_out;
      x.insert(x.end(), samples, samples + n);
      x.resize(x.size() + static_cast<size_t>(after) * kEdgeFrame, 0.0f);
      run.features = ComputeFbank(x.data(), x.size(), &run.num_fbank);
      plan.runs.push_back(std::move(run));
    }
    plan.alone = static_cast<int32_t>(plan.runs.size());
  }
  ModelRun run;
  if (before == 0 && after == 0) {
    run.features = plan.fbank;
    run.num_fbank = plan.num_fbank;
  } else {
    // A clip trimmed tightly around the speech hides its first and last
    // sounds from the model. It hears the clip with silence added; its output
    // is cut back to the clip's own frames, so the timeline does not change.
    std::vector<float> padded(static_cast<size_t>(before + after) * kEdgeFrame + n, 0.0f);
    std::copy(samples, samples + n, padded.begin() + static_cast<size_t>(before) * kEdgeFrame);
    run.features = ComputeFbank(padded.data(), static_cast<int32_t>(padded.size()), &run.num_fbank);
    run.skip = before;
    run.keep = n_out;
  }
  plan.runs.push_back(std::move(run));
  return plan;
}

AcousticOutput AcousticModel::Combine(const ModelPlan &plan,
                                      const std::vector<ModelOutput> &outputs) {
  // each run cut to the clip's frames
  if (plan.runs.empty() || outputs.size() != plan.runs.size()) {
    throw std::runtime_error("one model output is needed per planned run");
  }
  std::vector<AcousticOutput> outs;
  for (size_t r = 0; r != plan.runs.size(); ++r) {
    const ModelRun &run = plan.runs[r];
    const ModelOutput &mo = outputs[r];
    if (mo.num_frames < 0 || mo.vocab <= 0 ||
        mo.log_probs.size() != static_cast<size_t>(mo.num_frames) * mo.vocab) {
      throw std::runtime_error("a model output's log_probs do not have [frames][vocab] values");
    }
    for (const auto &kv : mo.layers) {
      auto d = mo.layer_dim.find(kv.first);
      if (d == mo.layer_dim.end() || d->second <= 0 ||
          kv.second.size() != static_cast<size_t>(mo.num_frames) * d->second) {
        throw std::runtime_error("the model output '" + kv.first +
                                 "' does not have [frames][dim] values");
      }
    }
    int32_t n = mo.num_frames, skip = run.skip, keep = run.keep;
    if (keep < 0) {
      skip = 0;
      keep = n;
    }
    skip = std::max(0, std::min(skip, n));
    keep = std::max(0, std::min(keep, n - skip));
    AcousticOutput o;
    o.vocab = mo.vocab;
    o.num_frames = keep;
    o.log_probs.assign(mo.log_probs.begin() + static_cast<size_t>(skip) * mo.vocab,
                       mo.log_probs.begin() + static_cast<size_t>(skip + keep) * mo.vocab);
    for (const auto &kv : mo.layers) {
      int32_t dim = mo.layer_dim.at(kv.first);
      o.layers[kv.first].assign(kv.second.begin() + static_cast<size_t>(skip) * dim,
                                kv.second.begin() + static_cast<size_t>(skip + keep) * dim);
      o.layer_dim[kv.first] = dim;
    }
    outs.push_back(std::move(o));
  }
  AcousticOutput out = outs[0];
  size_t m = outs.size();
  if (plan.alone >= 0) {
    if (static_cast<size_t>(plan.alone) >= outs.size()) {
      throw std::runtime_error("the plan's own-clip run is out of range");
    }
    out.log_probs_alone = std::move(outs[plan.alone].log_probs);
    m = plan.alone;
  }
  if (m > 1) {
    for (size_t c = 1; c != m; ++c) {
      bool same = outs[c].log_probs.size() == out.log_probs.size();
      for (const auto &kv : out.layers) {
        auto it = outs[c].layers.find(kv.first);
        same = same && it != outs[c].layers.end() && it->second.size() == kv.second.size();
      }
      if (!same) {
        throw std::runtime_error("the model outputs of the lead-in runs differ in size");
      }
    }
    // the model's hearing averaged over the carriers
    std::vector<double> st(m), e(m);
    for (size_t i = 0; i != out.log_probs.size(); ++i) {
      double mx = -INFINITY;
      for (size_t c = 0; c != m; ++c) {
        st[c] = outs[c].log_probs[i];
        mx = std::max(mx, st[c]);
      }
      for (size_t c = 0; c != m; ++c) e[c] = std::exp(st[c] - mx);
      out.log_probs[i] = static_cast<float>(mx + std::log(SumPairwise(e) / m));
    }
    for (auto &kv : out.layers) {
      std::vector<float> &v = kv.second;
      for (size_t i = 0; i != v.size(); ++i) {
        float acc = 0.0f;
        for (size_t c = 0; c != m; ++c) acc += outs[c].layers.at(kv.first)[i];
        v[i] = acc / static_cast<float>(m);
      }
    }
  }
  out.fbank = plan.fbank;
  out.num_fbank = plan.num_fbank;
  return out;
}

ModelOutput AcousticModel::Forward(const ModelRun &run,
                                   const std::vector<std::string> &extra) const {
  return impl_->Forward(run, extra);
}

AcousticOutput AcousticModel::Run(const float *samples, int32_t n,
                                  const EdgePadOptions &pad,
                                  const std::vector<std::string> &extra,
                                  const CarrierOptions *carriers) const {
  ModelPlan plan = Plan(samples, n, pad, carriers);
  std::vector<ModelOutput> outs;
  for (const ModelRun &run : plan.runs) outs.push_back(Forward(run, extra));
  return Combine(plan, outs);
}

}  // namespace pronunciada
